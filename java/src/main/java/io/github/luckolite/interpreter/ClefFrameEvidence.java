// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassClefHeaders.bassTailCenter;
import static io.github.luckolite.interpreter.BassClefHeaders.rawBassClef;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class ClefFrameEvidence {
    private ClefFrameEvidence() {}

    /** A curved staff can put the opening F-clef dots in a different local line phase. */
    static boolean provesLocalBassHeader(
            Component body, byte[] labels, byte[] gray, byte[] source, int width, int height,
            Staff local, float firstNoteX) {
        float gap = local.pitchGap;
        float reserve = firstNoteX - body.maxX();
        if (reserve < gap * 1.2f || reserve > gap * 11 || gray == null || source.length != gray.length)
            return false;
        var candidate = new AccidentalCandidate(body, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)
                || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)) return false;
        if (body.maxY() - body.minY() + 1 > gap * 3.7f) {
            // A long F-clef curl may reach nearly to the bottom rail. Its far
            // tip must turn left on both planes beyond the separately proved dots.
            return source != gray && body.area() >= gap * gap * 2.1f
                    // Scanned dots can bleed into the right rim. A separate dark core
                    // must still prove both dots on each plane and the full curled tail.
                    && (rawBassClef(body, gray, width, height, local, true, 165, 4.12f)
                            && rawBassClef(body, source, width, height, local, true, 145, 4.12f)
                        || rawBassClef(body, gray, width, height, local, true, 100, 4.12f)
                            && rawBassClef(body, source, width, height, local, true, 100, 4.12f))
                    && tallBassTail(body, gray, width, height, local, 165)
                    && tallBassTail(body, source, width, height, local, 145);
        }
        if (!rawBassClef(body, gray, width, height, local, true)
                || source != gray && !rawBassClef(body, source, width, height, local, true))
            return false;
        float top = local.pitchBottom - gap * 4;
        float upper = bassTailCenter(gray, width, height, body.minX(), body.maxX(), top, gap, 1.78f, 2.24f);
        float lower = bassTailCenter(gray, width, height, body.minX(), body.maxX(), top, gap, 2.35f, 2.90f);
        return lower < upper - gap * .31f;
    }

    private static boolean tallBassTail(Component body, byte[] gray, int width, int height,
            Staff staff, int inkLimit) {
        float gap = staff.pitchGap, top = staff.pitchBottom - gap * 4;
        float right = BassClefHeaders.bassTailCenter(gray, width, height, body.minX(), body.maxX(),
                top, gap, 1.78f, 2.24f, inkLimit);
        float tip = BassClefHeaders.bassTailCenter(gray, width, height, body.minX(), body.maxX(),
                top, gap, 2.95f, 3.58f, inkLimit);
        return tip <= right - gap * .68f;
    }

    /** Small G and F clefs often alternate, with the staff cutting the mask into fragments.
     * Read changes in print order so each consecutive return sees the new clef. */
    // Fragmented small clefs: a rule can separate the G crown from its coil,
    // while the F bulb itself is classified as a note. Require both printed
    // changes in one bar, with agreement on both image planes.
    static void pairedClefFragments(List<ClefGlyph> clefs, List<Component> glyphs,
            List<DetectedNote> notes, Staff[] owners, Staff staff,
            byte[] gray, byte[] source, int width, int height, java.util.Set<Component> consumed) {
        if (staff.count != 2 || staff.index != 1 || gray == null || source == null || source == gray || source.length != gray.length
                || staff.gap < 10 || staff.gap > 32 || clefs.size() != 1
                || clefs.get(0).clef() != ScoreNoteEvent.CLEF_BASS) return;
        float g = staff.gap;
        for (var coil : glyphs) {
            if (coil.minX() <= clefs.get(0).x() || coil.maxX() - coil.minX() < 1.3f * g
                    || coil.maxX() - coil.minX() > 2.2f * g || coil.area() < 1.5f * g * g
                    || Math.abs(coil.minY() - (staff.bottom - 2 * g)) > .5f * g
                    || Math.abs(coil.maxY() - (staff.bottom + g)) > .5f * g) continue;
            int center = -1;
            for (var crown : glyphs) {
                if (crown.minX() <= coil.minX() || crown.minX() > coil.maxX() || crown.maxX() < coil.maxX()
                        || crown.maxX() > coil.maxX() + .9f * g || Math.abs(crown.minY() - staff.top) > .45f * g
                        || crown.maxY() >= coil.minY() || crown.area() < .3f * g * g) continue;
                int x = (coil.minX() + crown.maxX()) / 2;
                if (reducedTrebleInk(gray, width, height, x, staff.bottom, g)
                        && reducedTrebleInk(source, width, height, x, staff.bottom, g)) {
                    if (center >= 0) return;
                    center = x;
                }
            }
            if (center < 0) continue;
            for (int i = 0; i < notes.size(); i++) {
                if (owners[i] != staff) continue;
                var bulb = notes.get(i);
                int bx = Math.round(bulb.head().centerX());
                if (bx - center < 6 * g || Math.abs(bulb.head().centerY() - staff.top - .8f * g) > .45f * g
                        || bulb.event().stemDirection() != 0 || bulb.event().tiedFromPrevious()) continue;
                int end = splitBassBeforeBarline(gray, source, width, height, bx, staff);
                if (end < 0) continue;
                boolean follows = false, intervenes = false, conflict = false;
                for (int j = 0; j < notes.size(); j++) {
                    if (owners[j] != staff || i == j) continue;
                    var n = notes.get(j);
                    float x = n.head().centerX();
                    if (x > center && x < bx - g) {
                        if (n.event().measureIndex() != bulb.event().measureIndex()) conflict = true;
                        intervenes = true;
                    } else if (x >= bx - g && x <= end) conflict = true;
                    else if (x > end && n.event().measureIndex() == bulb.event().measureIndex() + 1) follows = true;
                }
                if (!intervenes || !follows || conflict) continue;
                clefs.add(new ClefGlyph(coil.maxX(), ScoreNoteEvent.CLEF_TREBLE));
                clefs.add(new ClefGlyph(end, ScoreNoteEvent.CLEF_BASS));
                consumed.add(bulb.head());
                return;
            }
        }
    }

    static int splitBassBeforeBarline(byte[] gray, byte[] source, int width, int height, int x, Staff staff) {
        float gap = staff.gap, top = staff.top;
        if (gap < 10 || gap > 32 || x < gap || x + gap * 4.5f >= width
                || top < gap || top + gap * 4.5f >= height) return -1;
        int barline = -1;
        for (int col = x + Math.round(2.7f * gap); col <= x + 4.3f * gap; col++) {
            int count = 0;
            for (int y = Math.round(top); y < top + 4 * gap; y++)
                if ((gray[y * width + col] & 255) < 165 && (source[y * width + col] & 255) < 165) count++;
            if (count > 3.8f * gap) { barline = col; break; }
        }
        if (barline < 0) return -1;
        int left = x - Math.round(.4f * gap), right = x + Math.round(1.2f * gap);
        for (float shift : new float[]{0, -.25f, .25f}) {
            float y = top + shift * gap;
            // An offset estimate can turn the staff rule itself into a false tail.
            int from = x + Math.round(2.3f * gap), row = Math.round(y) * width, ink = 0;
            for (int col = from; col < barline; col++)
                if ((gray[row + col] & 255) < 165 && (source[row + col] & 255) < 165) ink++;
            if (ink < .8f * (barline - from)) continue;
            if (!returningBassCurl(gray, width, height, left, right, y, gap)
                    || !returningBassCurl(source, width, height, left, right, y, gap)) continue;
            int halo = Math.round(.32f * gap);
            // A thick rule can connect both dots to the curl. Require paper
            // on either side of each dot away from the rule on both planes.
            for (int col = right + halo; col <= right + gap && col + halo < barline; col++) {
                if (flankedDot(gray, source, width, col, y + .55f * gap, gap, halo)
                        && flankedDot(gray, source, width, col, y + 1.55f * gap, gap, halo))
                    return col + halo;
            }
        }
        return -1;
    }

    private static boolean flankedDot(byte[] gray, byte[] source, int width, int col,
            float center, float gap, int halo) {
        for (int y = Math.round(center - .17f * gap); y <= center + .17f * gap; y++)
            if (dotWithMargins(gray, width, col, y, halo) && dotWithMargins(source, width, col, y, halo))
                return true;
        return false;
    }

    private static boolean dotWithMargins(byte[] gray, int width, int col, int y, int halo) {
        return bassDotLuminance(gray, width, col, y) < 9 * 120
                && bassDotLuminance(gray, width, col - halo, y) > 9 * 155
                && bassDotLuminance(gray, width, col + halo, y) > 9 * 155;
    }

    static void addSplitClefChanges(List<ClefGlyph> clefs, List<Component> glyphs,
            List<DetectedNote> notes, Staff[] owners, Staff staff, int inherited,
            byte[] gray, byte[] source, int width, int height, List<Component> headerAccidentals) {
        if (staff.count != 2 || gray == null || source == null || gray.length != source.length) return;
        var parts = new ArrayList<Component>();
        for (var c : glyphs) {
            float g = staff.gap, w = c.maxX() - c.minX() + 1, h = c.maxY() - c.minY() + 1;
            if (g >= 10 && g <= 32 && w >= .65f * g && w <= 2.55f * g && h >= .85f * g
                    && h <= 5.7f * g && c.area() >= .3f * g * g && c.maxY() >= staff.top - g
                    && c.minY() <= staff.bottom + g) parts.add(c);
        }
        parts.sort(Comparator.comparingInt(c -> c.minX()));
        for (var c : parts) {
            int x = Math.round((c.minX() + c.maxX()) * .5f);
            var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
            float g = frame.gap, w = c.maxX() - c.minX() + 1, h = c.maxY() - c.minY() + 1;
            int previous = inherited;
            float priorX = -1;
            boolean covered = false;
            for (var mark : clefs) {
                if (mark.x() >= c.minX() && mark.x() <= c.maxX() + g * .28f) covered = true;
                if (mark.x() < c.minX() && mark.x() > priorX) {
                    priorX = mark.x();
                    previous = mark.clef();
                }
            }
            if (covered) continue;
            boolean bass = previous == ScoreNoteEvent.CLEF_TREBLE;
            if (bass) {
                if (staff.index != 1 || h > 2.85f * g || Math.abs(c.minY() - frame.top) > .6f * g) continue;
            } else if (previous != ScoreNoteEvent.CLEF_BASS
                    || w < 1.65f * g || h < 2.8f * g || Math.abs(c.maxY() - frame.bottom) > 1.45f * g
                    || c.area() < 1.45f * g * g) continue;
            boolean before = false, after = false;
            for (int i = 0; i < notes.size(); i++) {
                if (owners[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                float headX = notes.get(i).head().centerX();
                before |= headX > priorX && headX < c.minX();
                after |= headX > c.maxX() && headX - c.maxX() <= 6 * g;
            }
            if (!after || !before) continue;
            float[] local = PrintedDirectionStaff.printedRules(gray, width, height, x, frame.bottom, g);
            if (local != null && Math.abs(local[0] - frame.bottom) < .45f * g
                    && Math.abs(local[1] - g) < .12f * g) {
                g = local[1];
                frame = new Staff(local[0] - 4 * g, local[0], g);
            }
            if (!bass) {
                if (reducedTrebleInk(gray, width, height, x, frame.bottom, g)
                        && reducedTrebleInk(source, width, height, x, frame.bottom, g))
                    clefs.add(new ClefGlyph(c.maxX(), ScoreNoteEvent.CLEF_TREBLE));
            } else {
                int end = reducedBassEnd(gray, source, width, height, x, frame);
                if (end > x + .45f * g && !signatureOwnsBassReturn(c, end, frame, headerAccidentals))
                    clefs.add(new ClefGlyph(end, ScoreNoteEvent.CLEF_BASS));
            }
        }
    }

    // A flat bowl and the upright of the next flat can imitate a reduced F clef.
    // Require independent ownership of the exact curl and the dot column.
    private static boolean signatureOwnsBassReturn(Component curl, int end, Staff frame,
            List<Component> signature) {
        if (signature == null || !signature.contains(curl)) return false;
        int dot = end - Math.max(1, Math.round(frame.gap * .10f));
        for (var next : signature) {
            if (next.minX() > curl.maxX() && next.minX() <= dot && next.maxX() >= dot
                    && next.minY() <= frame.top + frame.gap * .75f
                    && next.maxY() >= frame.top + frame.gap * 1.09f) return true;
        }
        return false;
    }

    static int reducedBassEnd(byte[] gray, byte[] source, int width, int height, int x, Staff frame) {
        // The dots of a reduced F clef sit closer to the rule and the following bar.
        float g = frame.gap;
        int left = Math.round(x - 1.2f * g);
        return ruleTouchingBassEnd(gray, source, width, height, left, Math.round(left + 1.5f * g),
                frame, Math.max(3, Math.round(g * .22f)));
    }

    /** A printed staff rule can divide both the crown and the tail into separate labels. */
    static boolean reducedTrebleInk(byte[] ink, int width, int height, int x, float bottom, float gap) {
        if (gap < 10 || gap > 32 || x < gap * 1.3f || x >= width - gap * 1.3f
                || bottom < 4 * gap || bottom + gap >= height) return false;
        int crown = 0, coil = 0, tail = 0;
        for (int dy = Math.round(.28f * gap); dy < .75f * gap; dy++) {
            if (splitClefStroke(ink, width, x, Math.round(bottom - gap * 3) - dy,
                    gap, -.33f, .23f, .33f, .90f)) crown++;
            if (splitClefStroke(ink, width, x, Math.round(bottom) - dy,
                    gap, -1.15f, -.62f, .62f, 1.15f)) coil++;
            if (splitClefStroke(ink, width, x, Math.round(bottom) + dy,
                    gap, -.8f, -.18f, .18f, .74f)) tail++;
        }
        return crown >= gap * .12f && coil >= gap * .15f && tail >= gap * .12f;
    }

    static boolean splitClefStroke(byte[] ink, int width, int x, int y, float g,
            float start, float left, float right, float end) {
        int row = y * width + x;
        int a = Math.round(start * g), b = Math.round(end * g);
        while (a < b && (ink[row + a] & 255) >= 170) a++;
        while (b > a && (ink[row + b] & 255) >= 170) b--;
        if (a > g * left || b < g * right) return false;
        int paper = 0;
        for (int i = a + 1; i < b; i++) if ((ink[row + i] & 255) >= 170) paper++;
        return paper >= (b - a) * .23f;
    }

    static int ruleTouchingBassEnd(byte[] gray, byte[] source, int width, int height,
            int left, int right, Staff frame) {
        return ruleTouchingBassEnd(gray, source, width, height, left, right, frame,
                Math.max(3, Math.round(frame.gap * .28f)));
    }

    private static int ruleTouchingBassEnd(byte[] gray, byte[] source, int width, int height,
            int left, int right, Staff frame, int halo) {
        float gap = frame.gap, top = frame.top;
        int from = right + Math.max(2, Math.round(gap * .14f));
        int to = right + Math.round(gap * .99f);
        if (left < 1 || right - left < gap * 1.05f || to + halo + 2 >= width
                || top < 2 || top + gap * 3 >= height) return -1;
        if (!returningBassCurl(gray, width, height, left, right, top, gap)
                || source != gray && !returningBassCurl(source, width, height, left, right, top, gap))
            return -1;
        int first = -1, last = -1;
        for (int x = from; x <= to; x++) {
            boolean paired = false;
            for (int upper = Math.round(top + gap * .21f); upper <= Math.round(top + gap * .75f); upper++) {
                if (!bassDotCenter(gray, source, width, x, upper, halo)) continue;
                int bottom = Math.min(Math.round(top + gap * 1.7f), upper + Math.round(gap * 1.28f));
                for (int lower = Math.max(Math.round(top + gap * 1.09f), upper + Math.round(gap * .69f));
                        lower <= bottom; lower++)
                    if (bassDotCenter(gray, source, width, x, lower, halo)) {
                        paired = true;
                        break;
                    }
                if (paired) break;
            }
            if (!paired) continue;
            if (first < 0) first = x;
            else if (x - last > 1) return -1;
            last = x;
        }
        return first >= 0 && last > first && last - first <= gap * .63f
                ? last + Math.max(1, Math.round(gap * .10f)) : -1;
    }

    private static boolean returningBassCurl(byte[] gray, int width, int height, int left, int right,
            float top, float gap) {
        float start = bassTailCenter(gray, width, height, Math.round(left + gap * .58f),
                right, top, gap, 1.16f, 1.68f);
        float tail = bassTailCenter(gray, width, height, left, right, top, gap, 1.72f, 2.55f);
        float bulb = bassTailCenter(gray, width, height, left, Math.round(left + gap * .78f),
                top, gap, .37f, .98f);
        return Float.isFinite(bulb) && start > bulb + gap * .44f && tail < start - gap * .30f;
    }

    private static boolean bassDotCenter(byte[] gray, byte[] source, int width, int x, int y, int halo) {
        return localBassDot(gray, width, x, y, halo)
                && (source == gray || localBassDot(source, width, x, y, halo));
    }

    private static boolean localBassDot(byte[] gray, int width, int x, int y, int halo) {
        int center = bassDotLuminance(gray, width, x, y);
        return center < 9 * 140 && bassDotLuminance(gray, width, x + halo, y) - center >= 9 * 23
                && bassDotLuminance(gray, width, x, y + halo) - center >= 9 * 27;
    }

    private static int bassDotLuminance(byte[] gray, int width, int x, int y) {
        int light = 0;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                light += gray[(y + dy) * width + x + dx] & 255;
        return light;
    }

    private static boolean trebleFragmentLink(Component body, Component part, float gap) {
        // The existing joinHeaderClefFragments acquisition bounds, before its seed gate.
        return part.minX() >= body.minX() - gap * .2f
                && part.maxX() <= body.maxX() + gap * .6f
                && part.minY() >= body.minY() - gap * 2.5f
                && part.maxY() <= body.maxY() + gap * 2
                && part.minY() <= body.maxY() + gap * 1.2f
                && part.maxY() >= body.minY() - gap * 1.2f;
    }

    /** Acquire the complete raw-connected cohort before asking the unchanged whole-G model. */
    static List<Component> inRowTrebleCohorts(
            List<Component> glyphs,
            List<DetectedNote> notes,
            List<Staff> staffs,
            Staff staff,
            float firstHead,
            List<ClefGlyph> printed,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            ExactComponentMembers.Collector members,
            List<Component> headers,
            ExactComponentMembers.Budget budget) {
        int n = glyphs.size();
        if (!budget.take((long) n * n + n, 128L * n)) return List.of();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        float gap = staff.gap;
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                Component a = glyphs.get(i), b = glyphs.get(j);
                if (!trebleFragmentLink(a, b, gap) && !trebleFragmentLink(b, a, gap)) continue;
                int x = i, y = j;
                while (parent[x] != x) x = parent[x];
                while (parent[y] != y) y = parent[y];
                parent[y] = x;
            }
        Map<Integer, List<Component>> groups = new java.util.LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            int p = i;
            while (parent[p] != p) p = parent[p];
            groups.computeIfAbsent(p, unused -> new ArrayList<>()).add(glyphs.get(i));
        }
        List<Component> result = new ArrayList<>();
        List<Component> heads = notes.stream().map(DetectedNote::head).toList();
        for (List<Component> cohort : groups.values()) {
            if (cohort.size() < 2) continue;
            int left = width, right = -1, top = height, bottom = -1, area = 0;
            double sx = 0, sy = 0;
            for (Component c : cohort) {
                left = Math.min(left, c.minX());
                right = Math.max(right, c.maxX());
                top = Math.min(top, c.minY());
                bottom = Math.max(bottom, c.maxY());
                area += c.area();
                sx += (double) c.centerX() * c.area();
                sy += (double) c.centerY() * c.area();
            }
            Component union =
                    new Component(
                            area,
                            left,
                            right,
                            top,
                            bottom,
                            (float) (sx / area),
                            (float) (sy / area));
            if (left <= firstHead || !EnsembleKeySignatures.completeHeaderTreble(union, staff)) continue;
            boolean rival = false;
            for (ClefGlyph c : printed) if (c.x() >= left && c.x() <= right) rival = true;
            for (Staff other : staffs)
                if (other != staff && EnsembleKeySignatures.completeHeaderTreble(union, other)) rival = true;
            for (Component h : headers) if (boxesIntersect(union, h)) rival = true;
            for (Component h : heads) if (boxesIntersect(union, h)) rival = true;
            // Never consume a partial cohort while an intersecting original remains outside it.
            for (Component c : glyphs)
                if (cohort.stream().noneMatch(part -> part == c) && boxesIntersect(union, c))
                    rival = true;
            int w = right - left + 1, h = bottom - top + 1;
            long cells = (long) w * h;
            if (rival || cells > 65_536 || !budget.take(20 * cells, 16 * cells)) continue;
            float[] rails =
                    PrintedDirectionStaff.printedRules(
                            gray, width, height, union.centerX(), staff.pitchBottom, staff.pitchGap);
            if (rails == null
                    || Math.abs(rails[0] - staff.pitchBottom) > gap * 1.5f
                    || Math.abs(rails[1] - staff.pitchGap) > gap * .15f) continue;
            boolean[] owned = new boolean[(int) cells];
            List<int[]> footprints = new ArrayList<>();
            for (Component c : cohort) {
                var footprint = members.producerFootprint(c, budget);
                if (footprint == null
                        || footprint.parentIdentity() != null
                        || footprint.originalIdentity() != c
                        || !budget.take(c.area(), 4L * c.area())) {
                    rival = true;
                    break;
                }
                int[] pixels = footprint.pixels();
                if (pixels.length != c.area()) {
                    rival = true;
                    break;
                }
                footprints.add(pixels);
                for (int p : pixels) {
                    int x = p % width, y = p / width;
                    if (x < left
                            || x > right
                            || y < top
                            || y > bottom
                            || labels[p] != OmrMeasurePostProcessor.CLEF_OR_KEY) {
                        rival = true;
                        break;
                    }
                    int q = (y - top) * w + x - left;
                    if (owned[q]) {
                        rival = true;
                        break;
                    }
                    owned[q] = true;
                }
                if (rival) break;
            }
            if (rival) continue;
            // A rival is an actual admission by the unchanged accidental picker, not a label proxy.
            List<AccidentalCandidate> accidentalRoles = new ArrayList<>();
            for (Component c : cohort)
                accidentalRoles.add(
                        new AccidentalCandidate(c, OmrMeasurePostProcessor.CLEF_OR_KEY));
            accidentalRoles.add(
                    new AccidentalCandidate(union, OmrMeasurePostProcessor.CLEF_OR_KEY));
            if (!budget.take((long) notes.size() * notes.size() * accidentalRoles.size(), 0))
                continue;
            for (DetectedNote note : notes)
                if (AccidentalOwnership.chooseWrittenAccidental(
                                        labels,
                                        width,
                                        height,
                                        accidentalRoles,
                                        note.head(),
                                        note.staffGap(),
                                        heads,
                                        gray)
                                .glyph()
                        != null) {
                    rival = true;
                    break;
                }
            if (rival) continue;
            boolean[] ink = new boolean[(int) cells], seen = new boolean[(int) cells];
            int[] queue = new int[(int) cells];
            int seed = -1, dark = 0;
            for (int y = top; y <= bottom; y++)
                for (int x = left; x <= right; x++) {
                    int p = y * width + x, q = (y - top) * w + x - left;
                    if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) rival = true;
                    if ((gray[p] & 255) <= 175) {
                        ink[q] = true;
                        seed = q;
                        dark++;
                    }
                }
            if (rival || seed < 0) continue;
            int take = 0, count = 1;
            queue[0] = seed;
            seen[seed] = true;
            while (take < count) {
                int p = queue[take++], x = p % w, y = p / w;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                        int q = yy * w + xx;
                        if (ink[q] && !seen[q]) {
                            seen[q] = true;
                            queue[count++] = q;
                        }
                    }
            }
            if (count != dark) continue;
            for (int[] pixels : footprints) {
                boolean support = false;
                for (int p : pixels) if ((gray[p] & 255) <= 175) support = true;
                if (!support) rival = true;
            }
            if (!rival) result.add(union);
        }
        return result;
    }

    static boolean boxesIntersect(Component a, Component b) {
        return a.minX() <= b.maxX() && b.minX() <= a.maxX() && a.minY() <= b.maxY() && b.minY() <= a.maxY();
    }

    /** Existing bass-clef geometric model, supplied by the header guard's actual complete
     * bounded connected-component traversal. It does not issue a part, meter, or clock. */
    static boolean bassClefHeaderModel(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int area,
            int left,
            int right,
            int top,
            int bottom,
            float centerX,
            float centerY,
            float firstLine,
            float gap) {
        return BassClefHeaders.rawBassClef(
                new Component(area, left, right, top, bottom, centerX, centerY),
                labels,
                gray,
                width,
                height,
                new Staff(firstLine, firstLine + 4 * gap, gap));
    }

    // A single key flat has no neighboring sign to establish ownership.
    // Require a full clef and the flat bowl at the middle rule before the first bar.
    private static boolean firstFlatAfterClef(Component mark, Staff staff, float gap, int index,
            List<MeasureRegion> bars, int height, List<ScoreKeyChange> keys, List<Component> glyphs) {
        int fifths = 0;
        for (var key : keys) if (key.measureIndex() <= index) fifths = key.fifths();
        if (fifths != -1 || mark.maxY() - mark.minY() < 1.9f * gap || mark.maxY() - mark.minY() > 3f * gap
                || mark.maxX() - mark.minX() > 1.25f * gap) return false;
        float middle = (staff.top + staff.bottom) * .5f;
        if (mark.maxY() < middle + .25f * gap || mark.maxY() > middle + 1.1f * gap) return false;
        for (var other : bars)
            if (other.left() < bars.get(index).left() && middle >= other.top() * height
                    && middle <= other.bottom() * height) return false;
        for (var clef : glyphs)
            if (clef.maxX() < mark.minX() && mark.minX() - clef.maxX() < gap
                    && clef.minY() < staff.top - gap && clef.maxY() > staff.bottom + gap
                    && clef.maxX() - clef.minX() > 1.8f * gap && clef.maxX() - clef.minX() < 4f * gap)
                return true;
        return false;
    }

    static WrittenAccidentalChoice reviewWrittenAccidental(
            WrittenAccidentalChoice choice, Component head, Staff staff, float gap, int index,
            List<MeasureRegion> bars, int width, int height, List<ScoreKeyChange> keys,
            List<AccidentalCandidate> candidates, List<Component> glyphs, byte[] labels,
            byte[] gray, byte[] source, int beams, int step) {
        if (!(choice.glyph() instanceof Component mark)) return choice;
        if (choice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP && !choice.provedSharp()
                && !choice.naturalPrefix() && staff.count == 1 && beams == 2 && (step & 1) == 0
                && mark.maxX() >= head.minX() && mark.maxX() - head.minX() <= .32f * gap
                && mark.maxY() - mark.minY() >= 2.6f * gap && mark.maxY() - mark.minY() <= 3.4f * gap
                && Math.abs((mark.maxY() + mark.minY()) * .5f - head.centerY()) <= .22f * gap
                && BeamOccludedNatural.joinedNatural(labels, gray, source, width, height,
                        mark.minX(), head.minX(), head.centerY(), gap))
            return choice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        if ((choice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    || choice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT)
                && mark.maxX() < bars.get(index).left() * width - .5f * gap
                && (head.minX() - mark.maxX() >= 2 * gap && openingSignatureMember(
                            mark, staff, gap, index, bars, width, height, keys, choice.accidental(), candidates)
                    || choice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT && staff.count == 1
                        && head.minX() - mark.maxX() >= gap && firstFlatAfterClef(
                            mark, staff, gap, index, bars, height, keys, glyphs)))
            return new WrittenAccidentalChoice(
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, null, head, 0, 0, false);
        return choice;
    }

    /** A displaced chord accidental needs a partner. Adjacent signature signs can
     * satisfy that test too, even when the local mask has merged with a rule. */
    private static boolean openingSignatureMember(Component mark, Staff staff, float gap,
            int index, List<MeasureRegion> bars, int width, int height, List<ScoreKeyChange> keys,
            int accidental, List<AccidentalCandidate> candidates) {
        int fifths = 0;
        for (var key : keys) if (key.measureIndex() <= index) fifths = key.fifths();
        if (fifths * accidental < 2) return false;
        var bar = bars.get(index);
        float center = (staff.top + staff.bottom) * .5f / height;
        for (var other : bars)
            if (other.left() < bar.left() && center >= other.top() && center <= other.bottom())
                return false;
        float edge = bar.left() * width;
        for (var candidate : candidates) {
            Component c = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || c.maxX() >= edge || c.maxY() - c.minY() < 1.65f * gap
                    || c.maxY() - c.minY() > 3.6f * gap || c.maxX() - c.minX() > 1.35f * gap) continue;
            if (signatureInterval((c.centerX() - mark.centerX()) / gap,
                    (c.centerY() - mark.centerY()) / gap, accidental)) return true;
        }
        return false;
    }

    static boolean signatureInterval(float dx, float dy, int accidental) {
        if (!(Math.abs(dx) >= .55f && Math.abs(dx) <= 1.42f)) return false;
        float interval = dy * Math.signum(dx) * accidental;
        return Math.abs(interval - 1.5f) <= .35f || Math.abs(interval + 2) <= .35f;
    }

    /** A dense flat key printed on both opening staves owns its glyphs as well as the key value. */
    static void reservePairedOpeningFlatGlyphs(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            MeasureRegion opening, List<Staff> staffs, List<AccidentalCandidate> candidates,
            List<Component> heads, List<ScoreKeyChange> keys, List<Component> reserved) {
        if (gray == null || original == null || original.length != gray.length || keys.isEmpty()
                || keys.get(0).measureIndex() != 0) return;
        int count = -keys.get(0).fifths();
        if (count < 5 || count > 7) return;
        reservePairedFlatGlyphs(labels, gray, original, width, height, opening, staffs,
                candidates, heads, count, reserved);
    }

    static void reservePairedFlatGlyphs(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            MeasureRegion opening, List<Staff> staffs, List<AccidentalCandidate> candidates,
            List<Component> heads, int count, List<Component> reserved) {
        float edge = opening.left() * width;
        List<Component> upper = List.of(), lower = List.of();
        for (Staff staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height;
            if (staff.count != 2 || center < opening.top() || center > opening.bottom()) continue;
            var members = denseOpeningFlatMembers(
                    labels, gray, original, width, height, staff, edge, candidates, heads, count, reserved);
            if (staff.index == 0) upper = members;
            else lower = members;
        }
        if (upper.size() != count || lower.size() != count) return;
        for (int i = 0; i < count; i++)
            if (Math.abs(upper.get(i).centerX() - lower.get(i).centerX()) > .32f * staffs.get(0).gap)
                return;
        reserved.addAll(upper);
        reserved.addAll(lower);
    }

    private static List<Component> denseOpeningFlatMembers(
            byte[] labels, byte[] gray, byte[] original, int width, int height, Staff staff, float edge,
            List<AccidentalCandidate> candidates, List<Component> heads, int count, List<Component> reserved) {
        float gap = staff.gap;
        var clef = candidates.stream().filter(c -> c.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                && c.component().maxX() < edge - gap * 2.8f && c.component().maxX() > edge - gap * 8
                && c.component().centerY() > staff.top - gap && c.component().centerY() < staff.bottom + gap)
                .map(c -> c.component())
                .filter(c -> staff.index == 0 ? EnsembleKeySignatures.completeHeaderTreble(c, staff)
                        : count == 2 ? pairedTwoFlatBassClef(gray, original, width, height, staff, c)
                        : rawBassClef(c, gray, width, height, staff, true)
                                && rawBassClef(c, original, width, height, staff, true))
                .max(Comparator.comparingInt(Component::maxX)).orElse(null);
        if (clef == null) return List.of();
        boolean twoFlats = count == 2;
        float right = twoFlats ? edge - gap * .40f : edge + gap * .55f;
        var ordered = candidates.stream().filter(c -> c.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                && c.component().minX() > clef.maxX() && c.component().maxX() <= right
                && c.component().centerY() > staff.top - gap && c.component().centerY() < staff.bottom + gap
                && c.component().maxY() - c.component().minY() + 1 >= gap * 1.4f
                && AccidentalPitchCenters.isFlatGlyph(labels, width, height, c, gap))
                .sorted(Comparator.comparingDouble(c -> c.component().centerX())).toList();
        if (ordered.size() != count) return List.of();
        var first = ordered.get(0).component();
        var last = ordered.get(count - 1).component();
        if (first.centerX() - clef.maxX() < gap * .85f || first.centerX() - clef.maxX() > gap * 1.9f
                || last.maxX() < edge - gap * (twoFlats ? 1.05f : .9f)) return List.of();
        boolean spacedAttack = heads.stream().anyMatch(h -> h.minX() - last.maxX() >= gap * 1.25f
                && h.minX() - last.maxX() <= gap * 3.2f && h.centerY() >= staff.top - gap * 3
                && h.centerY() <= staff.bottom + gap * 2 && h.area() >= gap * gap * .5f);
        if (!spacedAttack) return List.of();
        int[] steps = staff.index == 0 ? new int[]{4, 7, 3, 6, 2, 5, 1}
                : new int[]{2, 5, 1, 4, 0, 3, 6};
        int preparedCount = 0, originalCount = 0;
        var stepOffsets = new float[count];
        float previous = first.centerX() - gap;
        var result = new ArrayList<Component>(count);
        for (int i = 0; i < count; i++) {
            AccidentalCandidate flat = ordered.get(i);
            Component glyph = flat.component();
            float separation = glyph.centerX() - previous;
            if (separation < gap * .62f || separation > gap * 1.15f) return List.of();
            Staff frame = EnsembleKeySignatures.headerPrintedFrame(staff, glyph.centerX());
            float pitch = (frame.bottom - AccidentalPitchCenters.flatPitchCenter(labels, width, flat, frame.gap)) * 2 / frame.gap;
            stepOffsets[i] = pitch - steps[i];
            // A touching neighbor's left spine cannot complete this flat's own profile.
            int ownRight = twoFlats && i + 1 < count
                    ? Math.min(glyph.maxX(), ordered.get(i + 1).component().minX() - 2) : glyph.maxX();
            if (PrintedFlatGlyph.matches(gray, width, height, glyph.minX(), glyph.minY(),
                    ownRight, glyph.maxY(), frame.gap)) preparedCount++;
            if (PrintedFlatGlyph.matches(original, width, height, glyph.minX(), glyph.minY(),
                    ownRight, glyph.maxY(), frame.gap)) originalCount++;
            previous = glyph.centerX();
            result.add(glyph);
        }
        boolean proved = twoFlats ? preparedCount == count && originalCount == count
                : preparedCount >= count - 1 && originalCount * 2 >= count;
        // A run already owned by key detection can corroborate the opposite staff when some raw
        // profiles are faint. The complete run still has to pass spacing, pitch and staff alignment.
        boolean alreadyOwned = !twoFlats && result.stream().allMatch(
                glyph -> reserved.stream().anyMatch(header -> headerContainsAccidental(header, glyph)));
        if (flatHeaderPhaseMatches(stepOffsets, 0f))
            return proved || alreadyOwned ? result : List.of();
        if (twoFlats || !proved) return List.of();

        // A full-height track can put the whole clef header slightly off phase. Fit a
        // common offset only when the complete run already has independent flat ink.
        java.util.Arrays.sort(stepOffsets);
        float shift = (stepOffsets[(count - 1) / 2] + stepOffsets[count / 2]) * .5f;
        return Math.abs(shift) <= .75f && flatHeaderPhaseMatches(stepOffsets, shift)
                ? result : List.of();
    }

    private static boolean flatHeaderPhaseMatches(float[] offsets, float shift) {
        int displaced = 0;
        for (float offset : offsets) {
            float error = Math.abs(offset - shift);
            if (error > 1.48f || error > .65f && ++displaced > 1) return false;
        }
        return true;
    }

    static boolean headerContainsAccidental(Component header, Component glyph) {
        return glyph.minX() >= header.minX() && glyph.maxX() <= header.maxX()
                && glyph.minY() >= header.minY() && glyph.maxY() <= header.maxY();
    }

    private static boolean pairedTwoFlatBassClef(
            byte[] gray, byte[] original, int width, int height, Staff staff, Component body) {
        float x = body.maxX() + staff.gap * 2;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, x, staff.bottom, staff.gap);
        var raw = PrintedDirectionStaff.printedRules(original, width, height, x, staff.bottom, staff.gap);
        if (prepared == null || raw == null || Math.abs(prepared[0] - raw[0]) > staff.gap * .13f
                || Math.abs(prepared[1] - raw[1]) > staff.gap * .07f) return false;
        var frame = new Staff(raw[0] - raw[1] * 4, raw[0], raw[1]);
        return rawBassClef(body, gray, width, height, frame, true, 130, 4.0f)
                && rawBassClef(body, original, width, height, frame, true, 130, 4.0f);
    }

    static boolean orderedTerminalFlat(byte[] gray, byte[] source, int width, int height,
            int left, int right, float pitch, float gap) {
        for (int phase = -2; phase <= 2; phase++) {
            int top = Math.round(pitch + phase - gap * 1.68f);
            int bottom = Math.round(pitch + phase + gap * .86f);
            if (PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap)
                    && PrintedFlatGlyph.matches(source, width, height, left, top, right, bottom, gap))
                return true;
        }
        return false;
    }

    static boolean denseFlatShaft(byte[] gray, byte[] source, int width, int height,
            int x, float pitch, float gap) {
        int top = Math.round(pitch - gap * 1.35f), bottom = Math.round(pitch + gap * .22f);
        if (x < 0 || x >= width || top < 0 || bottom >= height) return false;
        int ink = 0;
        for (int y = top; y <= bottom; y++)
            if ((gray[y * width + x] & 255) < 140 && (source[y * width + x] & 255) < 140) ink++;
        return ink >= (bottom - top + 1) * .90f;
    }
}
