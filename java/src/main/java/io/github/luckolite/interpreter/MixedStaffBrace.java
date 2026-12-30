// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** An invocation-local witness that the bottom two staves share a printed brace in each system. */
final class MixedStaffBrace {
    private static final float[] OPENING_SHEARS = {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f};

    record SystemPair(int firstMeasureIndex, int measureCount, int staffCount,
                  List<Float> openingBounds, List<Float> closingBounds) {
        SystemPair {
            openingBounds = List.copyOf(openingBounds);
            closingBounds = List.copyOf(closingBounds);
        }
    }

    private MixedStaffBrace() {}

    /** Retain a uniform expanded page's printed piano pair, or evidence for a page-edge tie. */
    static List<SystemPair> pageProof(List<SystemPair> existing, List<ScoreNoteEvent> notes,
            SelectedMeasureOrigins origins, List<MeasureRegion> measures, byte[] labels,
            java.util.function.Supplier<List<PlayingTechniqueDetector.Staff>> staffs,
            byte[] source, byte[] prepared, int width, int height) {
        if (!existing.isEmpty() || origins == null || !needsSourceProof(notes, measures.size())) return existing;
        var frames = origins.braceStaffFrames(measures, labels, false);
        return frames.isEmpty() ? existing : prove(frames, staffs.get(), measures, source, prepared, width, height);
    }

    static boolean needsSourceProof(List<ScoreNoteEvent> notes, int measureCount) {
        return !notes.isEmpty() && notes.stream().allMatch(note -> note.staffCount() == 3)
                || hasPageEdgeShoulder(notes, measureCount);
    }

    static boolean hasPageEdgeShoulder(List<ScoreNoteEvent> notes, int measureCount) {
        int last = measureCount - 1;
        return notes.stream().anyMatch(n -> n.kind() == ScoreNoteEvent.Kind.PITCHED
                && (n.staffCount() == 2 || n.staffCount() == 3) && (n.boundaryTies() & ~15) == 0
                && (n.measureIndex() == last && (n.boundaryTies() & 12) != 0
                    || n.measureIndex() == 0 && (n.boundaryTies() & 3) != 0));
    }

    static boolean continuesAcrossPage(List<SystemPair> braces, ScoreNoteEvent earlier, ScoreNoteEvent later) {
        if (!continues(braces, earlier, later) || ((earlier.boundaryTies() | later.boundaryTies()) & 16) != 0)
            return false;
        int clef = earlier.staffIndex() == earlier.staffCount() - 1
                ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE;
        return earlier.clefBottomDiatonic() == clef
                && earlier.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && later.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    /** Only a change at the seam of two proved systems can keep a piano hand. */
    static boolean continues(List<SystemPair> braces, ScoreNoteEvent earlier, ScoreNoteEvent later) {
        return later.staffIndex() - later.staffCount() == earlier.staffIndex() - earlier.staffCount()
                && later.staffIndex() >= later.staffCount() - 2
                && earlier.staffIndex() >= earlier.staffCount() - 2
                && !earlier.crossStaffBeam() && !later.crossStaffBeam()
                && earlier.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && earlier.clefBottomDiatonic() == later.clefBottomDiatonic()
                && provesTransition(braces, earlier, later);
    }

    static boolean provesTransition(List<SystemPair> braces, ScoreNoteEvent earlier, ScoreNoteEvent later) {
        if (braces.isEmpty() || earlier.staffCount() + later.staffCount() != 5
                || Math.min(earlier.staffCount(), later.staffCount()) != 2
                || later.measureIndex() != earlier.measureIndex() + 1) return false;
        for (int i = 1; i < braces.size(); i++) {
            var right = braces.get(i);
            if (right.firstMeasureIndex() != later.measureIndex()
                    || right.staffCount() != later.staffCount()) continue;
            var left = braces.get(i - 1);
            return left.firstMeasureIndex() + left.measureCount() == later.measureIndex()
                    && left.staffCount() == earlier.staffCount();
        }
        return false;
    }

    static List<SystemPair> prove(List<SelectedMeasureOrigins.PhysicalMember> tracks,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            byte[] source, byte[] prepared, int width, int height) {
        if (tracks.size() < 2 || staffs.size() != tracks.size() || measures.isEmpty() || source == null
                || prepared == null || source.length != (long) width * height || prepared.length != source.length)
            return List.of();
        var verifiedTracks = new ArrayList<SelectedMeasureOrigins.PhysicalMember>(tracks.size());
        for (var track : tracks) {
            var verified = track.track == null ? straightBraceFrame(track, source, prepared, width, height) : track;
            if (verified == null) return List.of();
            verifiedTracks.add(verified);
        }
        tracks = verifiedTracks;
        var systems = new ArrayList<SystemPair>();
        int start = 0, first = 0;
        while (start < measures.size()) {
            int end = start + 1;
            while (end < measures.size() && measures.get(end - 1).bottom() >= measures.get(end).top()) end++;
            if (first >= staffs.size()) return List.of();
            int count = staffs.get(first).count();
            if ((count != 2 && count != 3) || first + count > staffs.size()) return List.of();
            for (int lane = 0; lane < count; lane++) {
                var staff = staffs.get(first + lane);
                var track = tracks.get(first + lane);
                if (staff.index() != lane || staff.count() != count
                        || track.rows == null && (count != 3
                            || !supportedTrack(track, source, prepared, width, height))
                        || !sameStaffFrame(track, staff)) return List.of();
            }
            var upper = tracks.get(first + count - 2);
            var lower = tracks.get(first + count - 1);
            var opening = measures.get(start);
            float edge = opening.left() * width;
            if (!braced(upper, lower, source, prepared, width, height, edge)
                    || count == 3 && braced(tracks.get(first), upper, source, prepared, width, height, edge))
                return List.of();
            var closing = measures.get(end - 1);
            var openingRails = tracks.get(first).track.at(opening.left() * width);
            var closingRails = lower.track.at(closing.right() * width);
            if (Math.abs(opening.top() * height - (openingRails[0] - 4 * openingRails[1])) > openingRails[1] * 9
                    || Math.abs(closing.bottom() * height - closingRails[0]) > closingRails[1] * 9) return List.of();
            systems.add(new SystemPair(start, end - start, count, bounds(opening), bounds(closing)));
            first += count;
            start = end;
        }
        return first == staffs.size() ? List.copyOf(systems) : List.of();
    }

    /** Fail closed when notation processing has changed the proved system boundaries. */
    // The two leaves of a spread share vertical coordinates after projection. Only
    // a witnessed boundary between two wholly separate columns can survive that reset.
    static boolean separateLeaves(List<MeasureRegion> measures, int split) {
        if (split <= 0 || split >= measures.size()) return false;
        float leftEnd = 0, rightStart = 1;
        for (int i = 0; i < measures.size(); i++) {
            var m = measures.get(i);
            if (!(0 <= m.left() && m.left() < m.right() && m.right() <= 1
                    && 0 <= m.top() && m.top() < m.bottom() && m.bottom() <= 1)) return false;
            if (i < split) leftEnd = Math.max(leftEnd, m.right());
            else rightStart = Math.min(rightStart, m.left());
        }
        return (double) rightStart - leftEnd >= .02;
    }

    static List<SystemPair> retain(List<SystemPair> braces, List<MeasureRegion> measures) {
        return retain(braces, measures, -1);
    }

    static List<SystemPair> retain(List<SystemPair> braces, List<MeasureRegion> measures, int leafStart) {
        int first = 0;
        for (var proof : braces) {
            int end = first + proof.measureCount();
            if (first != proof.firstMeasureIndex() || end <= first || end > measures.size()
                    || !proof.openingBounds().equals(bounds(measures.get(first)))
                    || !proof.closingBounds().equals(bounds(measures.get(end - 1)))) return List.of();
            for (int bar = first + 1; bar < end; bar++)
                if (measures.get(bar - 1).bottom() < measures.get(bar).top()) return List.of();
            if (end < measures.size() && measures.get(end - 1).bottom() >= measures.get(end).top()) {
                if (leafStart != end || !separateLeaves(measures, end)) return List.of();
            }
            first = end;
        }
        return first == measures.size() ? braces : List.of();
    }

    static List<SystemPair> exportProof(List<SystemPair> early, List<SelectedMeasureOrigins.PhysicalMember> tracks,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            byte[] source, byte[] prepared, int width, int height) {
        var retained = retain(early, measures);
        return retained.isEmpty() ? prove(tracks, staffs, measures, source, prepared, width, height) : retained;
    }

    private static SelectedMeasureOrigins.PhysicalMember straightBraceFrame(
            SelectedMeasureOrigins.PhysicalMember member, byte[] source, byte[] prepared, int width, int height) {
        if (member.rows == null || member.rows.length != 5 || !Float.isFinite(member.gap + member.slope)
                || member.gap < 6 || member.gap > 36 || member.right - member.left < 12 * member.gap) return null;
        for (int line = 0; line < 4; line++) {
            if (Math.abs(member.rows[4] - member.rows[line] - (4 - line) * member.gap) > member.gap * .25f)
                return null;
        }
        var track = StaffPitchTrack.linear(width, member.rows[4], member.gap, member.slope);
        PrintedStaffAdmission.Rules rules =
                (line, x) -> member.rows[4] - (4 - line) * member.gap + member.slope * (x - width * .5f);
        if (!railSupport(member, rules, source, prepared, width, height)) return null;
        return new SelectedMeasureOrigins.PhysicalMember(member.owner, member.rows, member.gap,
                member.left, member.right, member.slope, track);
    }

    private static boolean supportedTrack(SelectedMeasureOrigins.PhysicalMember member,
            byte[] source, byte[] prepared, int width, int height) {
        if (source == prepared || member.track == null || !Float.isFinite(member.gap)
                || member.gap < 6 || member.gap > 36 || member.right - member.left < 12 * member.gap)
            return false;
        return railSupport(member, new PrintedStaffAdmission.Rules() {
            private int column = -1;
            private float[] rails;

            @Override public float y(int line, int x) {
                if (x != column) {
                    rails = member.track.at(x);
                    column = x;
                }
                return rails[0] - (4 - line) * rails[1];
            }
        }, source, prepared, width, height);
    }

    private static boolean railSupport(SelectedMeasureOrigins.PhysicalMember member,
            PrintedStaffAdmission.Rules rules, byte[] source, byte[] prepared, int width, int height) {
        for (byte[] plane : source == prepared ? new byte[][] {source} : new byte[][] {source, prepared}) {
            var evidence = PrintedStaffAdmission.railEvidence(plane, width, height, member.left, member.right,
                    member.gap, rules);
            if (evidence.alignedColumns() < evidence.columns() * .24f
                    || evidence.longestRun() < member.gap * 3) return false;
        }
        return true;
    }

    private static boolean sameStaffFrame(SelectedMeasureOrigins.PhysicalMember track,
            PlayingTechniqueDetector.Staff staff) {
        if (track.rows != null && Math.abs(track.rows[0] - staff.top()) <= track.gap * .55f) return true;
        if (track.track == null) return false;
        // On a warped page the two passes can anchor the same staff at different columns.
        for (int i = 3; i <= 7; i++) {
            int x = track.left + (track.right - track.left) * i / 10;
            var rails = track.track.at(x);
            if (Math.abs(rails[0] - 4 * rails[1] - staff.top()) <= track.gap * .55f
                    && Math.abs(rails[0] - staff.bottom()) <= track.gap * .55f
                    && Math.abs(rails[1] - staff.gap()) <= track.gap * .2f) return true;
        }
        return false;
    }

    /** An explicit lower brace proves a wide ensemble pair even on a single system. */
    static List<SystemPair> wideEnsembleProof(List<PlayingTechniqueDetector.Staff> rows,
            ScorePageInterpretation score, byte[] source, byte[] prepared, int width, int height) {
        if (source == null || prepared == null || source == prepared || source.length != (long) width * height
                || prepared.length != source.length || rows.size() < 4) return List.of();
        int count = rows.get(0).count();
        if (count < 4 || count > 16 || rows.size() % count != 0
                || score.notes().stream().anyMatch(n -> n.staffCount() != count)
                || score.rests().stream().anyMatch(rest -> rest.staffCount() != count)) return List.of();
        var measures = score.measures();
        var result = new ArrayList<SystemPair>();
        int start = 0;
        for (int first = 0; first < rows.size(); first += count) {
            int end = start;
            var upper = rows.get(first);
            var lower = rows.get(first + count - 1);
            while (end < measures.size() && measures.get(end).top() * height <= upper.bottom()
                    && measures.get(end).bottom() * height >= lower.top()) end++;
            if (start == end) return List.of();
            int x = Math.round(measures.get(start).left() * width);
            var lowerPairTop = rows.get(first + count - 2);
            float lowerGap = (lowerPairTop.gap() + lower.gap()) * .5f;
            if (!GrandStaffDynamics.hasBrace(source, width, height, x, lowerPairTop.top(), lower.bottom(), lowerGap)
                    || !GrandStaffDynamics.hasBrace(prepared, width, height, x, lowerPairTop.top(), lower.bottom(), lowerGap))
                return List.of();
            for (int lane = 0; lane < count; lane++) {
                var above = rows.get(first + lane);
                if (above.index() != lane || above.count() != count) return List.of();
                if (lane >= count - 2) continue;
                var below = rows.get(first + lane + 1);
                float gap = (above.gap() + below.gap()) * .5f;
                if (GrandStaffDynamics.hasBrace(source, width, height, x, above.top(), below.bottom(), gap)
                        || GrandStaffDynamics.hasBrace(prepared, width, height, x, above.top(), below.bottom(), gap))
                    return List.of();
            }
            result.add(new SystemPair(start, end - start, count, bounds(measures.get(start)),
                    bounds(measures.get(end - 1))));
            start = end;
        }
        return start == measures.size() && !retain(result, measures).isEmpty() ? List.copyOf(result) : List.of();
    }

    private static List<Float> bounds(MeasureRegion measure) {
        return List.of(measure.left(), measure.right(), measure.top(), measure.bottom());
    }

    private static boolean braced(SelectedMeasureOrigins.PhysicalMember upper,
            SelectedMeasureOrigins.PhysicalMember lower, byte[] source, byte[] prepared,
            int width, int height, float edge) {
        if (upper.track == null || lower.track == null) return false;
        float gap = (upper.gap + lower.gap) * .5f;
        if (gap < 6 || gap > 36) return false;
        int first = Math.min(upper.left, lower.left);
        if (Math.abs(upper.left - lower.left) > gap * 5) {
            // A margin streak can extend one track, or faint rules can delay its start.
            // Only the unique start beside the first bar may nominate the shared brace.
            boolean high = edge - 13 * gap <= upper.left && upper.left <= edge + gap;
            boolean low = edge - 13 * gap <= lower.left && lower.left <= edge + gap;
            if (source == prepared || high == low) return false;
            first = high ? upper.left : lower.left;
        }
        // When both tracks start inside the music, look back from the
        // first measure for a shared rule and brace on both exposures.
        boolean delayed = source != prepared && first > edge + gap
                && Math.max(upper.left, lower.left) <= edge + 5 * gap;
        if (delayed) first = Math.max(0, Math.round(edge - gap * 10));
        int last = delayed ? Math.round(edge) : first + Math.round(gap * 3);
        int step = Math.max(2, Math.round(gap * (delayed ? .8f : .2f)));
        for (int x = first; x <= last; x += step) {
            var upperRails = upper.track.at(x);
            var lowerRails = lower.track.at(x);
            float top = upperRails[0] - 4 * upperRails[1], bottom = lowerRails[0];
            if (bottom - top < gap * 8 || bottom - top > gap * 27) continue;
            for (float shear : OPENING_SHEARS) {
                if (registeredBraceAt(source, prepared, width, height, x, top, bottom, gap, shear))
                    return true;
            }
        }
        return false;
    }

    static boolean registeredBraceAt(byte[] source, byte[] prepared, int width, int height,
            int x, float top, float bottom, float gap, float shear) {
        return (source == prepared || projectedBrace(prepared, width, height, x, top, bottom, gap, shear, false))
                && projectedBrace(source, width, height, x, top, bottom, gap, shear, source != prepared);
    }

    private static boolean projectedBrace(byte[] ink, int width, int height, int x,
            float top, float bottom, float gap, float shear, boolean allowDarkPaper) {
        int left = Math.max(0, x - Math.round(gap * 8)), right = Math.min(width, x + Math.round(gap * 4));
        int y0 = Math.max(0, Math.round(top - gap * 2)), y1 = Math.min(height, Math.round(bottom + gap * 2) + 1);
        if (right <= left || y1 <= y0) return false;
        int stride = right - left, rows = y1 - y0;
        byte[] projected = new byte[stride * rows];
        float middle = (top + bottom) * .5f;
        for (int y = y0; y < y1; y++) {
            int shift = Math.round((y - middle) * shear);
            for (int col = left; col < right; col++) {
                int sourceX = col + shift;
                projected[(y-y0)*stride+col-left] = sourceX >= 0 && sourceX < width
                        ? ink[y*width+sourceX] : (byte) 255;
            }
        }
        if (GrandStaffDynamics.braceBesideOpeningRule(projected, stride, rows,
                x-left, top-y0, bottom-y0, gap, true)) return true;
        if (!allowDarkPaper || !normalizeDarkBracePaper(projected, stride, x-left, top-y0, bottom-y0))
            return false;
        return GrandStaffDynamics.braceBesideOpeningRule(projected, stride, rows,
                x-left, top-y0, bottom-y0, gap, true);
    }

    /** Use one monotone intensity scale. The original must still prove the entire contour. */
    private static boolean normalizeDarkBracePaper(byte[] projected, int width, int before, float top, float bottom) {
        int from = Math.max(0, (int) Math.ceil(top)), to = Math.min(projected.length / width - 1, (int) bottom);
        int pixels = before * (to - from + 1);
        if (pixels <= 0) return false;
        int[] histogram = new int[256];
        for (int y = from; y <= to; y++)
            for (int x = 0; x < before; x++)
                histogram[projected[y * width + x] & 255]++;
        int paper = braceTone(histogram, (pixels * 3 + 3) / 4);
        int stroke = braceTone(histogram, (pixels + 9) / 10);
        if (paper < 55 || paper >= 158 || paper - stroke < 28 || stroke >= .72f * paper) return false;
        for (int i = 0; i < projected.length; i++)
            projected[i] = (byte) Math.min(255, (projected[i] & 255) * 245 / paper);
        return true;
    }

    private static int braceTone(int[] histogram, int rank) {
        for (int tone = 0; tone < histogram.length; tone++)
            if ((rank -= histogram[tone]) <= 0) return tone;
        return 255;
    }

    // A printed F clef above a separately proved piano can belong to a vocal
    // part. Keep the ordinary bass veto when the part boundary is unknown.
    static int independentBassLimit(List<PlayingTechniqueDetector.Staff> rows,
            ScorePageInterpretation score, byte[] source, byte[] corrected, int width, int height) {
        if (score.notes().stream().noneMatch(n -> n.staffCount() >= 4 && n.staffIndex() + 2 < n.staffCount()
                && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS)) return -1;
        return ensembleUpper(rows, score, source, corrected, width, height);
    }

    /** Independently connected G/F rows recur at the same station in a larger ensemble. */
    static int ensembleUpper(List<PlayingTechniqueDetector.Staff> rows, ScorePageInterpretation score,
            byte[] source, byte[] corrected, int width, int height) {
        if (source == null || corrected == null || source == corrected || source.length != (long) width * height
                || corrected.length != source.length || score.notes().isEmpty()) return -1;
        int count = score.notes().get(0).staffCount();
        if (count < 3 || count > 16 || score.notes().stream().anyMatch(n -> n.staffCount() != count)
                || score.rests().stream().anyMatch(rest -> rest.staffCount() != count)) return -1;
        if (!wideEnsembleProof(rows, score, source, corrected, width, height).isEmpty())
            return count - 2;
        int candidate = -1;
        for (int staff = 0; staff + 1 < count; staff++) {
            final int upper = staff;
            var a = score.notes().stream().filter(n -> n.staffIndex() == upper).toList();
            var b = score.notes().stream().filter(n -> n.staffIndex() == upper + 1).toList();
            if (a.size() < 3 || b.size() < 3
                    || a.stream().anyMatch(n -> n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE)
                    || b.stream().anyMatch(n -> n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS)) continue;
            if (candidate >= 0) return -1;
            candidate = staff;
        }
        if (candidate < 0) return -1;
        var active = rows.stream().filter(row -> row.count() == count).toList();
        if (active.size() < 2 * count || active.size() % count != 0) return -1;
        int totalRules = 0, joinedRules = 0;
        for (int first = 0; first < active.size(); first += count) {
            for (int i = 0; i < count; i++) if (active.get(first + i).index() != i) return -1;
            var firstRow = active.get(first);
            var lastRow = active.get(first + count - 1);
            int rules = 0, joined = 0;
            for (var bar : score.measures()) {
                if (bar.top() * height > firstRow.bottom() || bar.bottom() * height < lastRow.top()) continue;
                rules++;
                int x = Math.round(bar.right() * width);
                for (int i = 0; i + 1 < count; i++) {
                    var a = active.get(first+i);
                    var b = active.get(first+i+1);
                    float gap = .5f * (a.gap()+b.gap());
                    boolean raw = crossingRule(source,width,height,x,a,b,gap);
                    boolean clean = crossingRule(corrected,width,height,x,a,b,gap);
                    if (i == candidate) {
                        if (raw && clean) joined++;
                    } else if (raw || clean) return -1;
                }
            }
            if (rules < 2 || joined < 2 || joined * 3 < rules * 2) return -1;
            totalRules += rules;
            joinedRules += joined;
        }
        return joinedRules >= 4 && joinedRules * 3 >= totalRules * 2
                ? candidate : -1;
    }

    static boolean crossingRule(byte[] gray, int width, int height, int x,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower, float gap) {
        int top = Math.max(0, Math.round(upper.bottom()) + 2);
        int bottom = Math.min(height - 1, Math.round(lower.top()) - 2);
        if (gap < 6 || gap > 36 || bottom - top < 2 * gap) return false;
        int flank = Math.max(2, Math.round(.48f*gap));
        for (int u = Math.max(flank, Math.round(x-gap)); u <= Math.min(width-1-flank, Math.round(x+1.5f*gap)); u++) {
            int connected = 0, left = 0, right = 0;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y*width+u-1]&255)<165 || (gray[y*width+u]&255)<165
                        || (gray[y*width+u+1]&255)<165) connected++;
                if ((gray[y*width+u-flank]&255)<165) left++;
                if ((gray[y*width+u+flank]&255)<165) right++;
            }
            int span = bottom-top+1;
            if (connected >= .9f*span && left < .4f*span && right < .4f*span) return true;
        }
        return false;
    }
}
