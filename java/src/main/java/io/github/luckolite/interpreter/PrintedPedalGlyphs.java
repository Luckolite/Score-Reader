// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Bounded optical candidates; callers must independently prove staff and musical anchors. */
final class PrintedPedalGlyphs {
    record Mark(int kind, int left, int top, int right, int bottom, float score) {}

    private record Part(int l, int t, int r, int b, int ink) {}

    final PortableOrnamentGlyphs styles = new PortableOrnamentGlyphs();
    private final PortableOrnamentGlyphs templates = new PortableOrnamentGlyphs();

    PrintedPedalGlyphs(byte[] down, int dw, int dh, byte[] up, int uw, int uh) {
        templates.add(down, dw, dh, 1, false);
        templates.add(up, uw, uh, 2, false);
    }

    static PrintedPedalGlyphs load(java.io.InputStream stream) throws java.io.IOException {
        var input = new java.io.DataInputStream(Objects.requireNonNull(stream));
        int magic = input.readInt(), count = input.readInt();
        if (magic != 0x50444731 || (count != 2 && count != 5))
            throw new java.io.IOException("Invalid pedal template header");
        byte[][] pixels = new byte[count][];
        int[] widths = new int[count], heights = new int[count];
        for (int i = 0; i < count; i++) {
            int kind = input.readInt(), width = input.readInt(), height = input.readInt();
            if (kind != i + 1 || width < 8 || width > 512 || height < 8 || height > 256)
                throw new java.io.IOException("Invalid pedal template dimensions or kind");
            widths[i] = width;
            heights[i] = height;
            pixels[i] = new byte[width * height];
            input.readFully(pixels[i]);
        }
        if (input.read() != -1) throw new java.io.IOException("Trailing pedal template bytes");
        var reader = new PrintedPedalGlyphs(
                pixels[0], widths[0], heights[0], pixels[1], widths[1], heights[1]);
        for (int i = 0; i < count; i++)
            reader.styles.add(pixels[i], widths[i], heights[i], i + 1, false);
        return reader;
    }

    record OwnedMark(Mark mark, PlayingTechniqueDetector.Staff staff, Mark partner) {
        OwnedMark(Mark mark, PlayingTechniqueDetector.Staff staff) {
            this(mark, staff, null);
        }
    }

    record HeadReconciliation(List<ScoreNoteEvent> notes, List<OwnedMark> marks) {}

    static List<OwnedMark> retainStaffContact(List<OwnedMark> regular, List<OwnedMark> contact) {
        if (contact.isEmpty()) return regular;
        var result = new ArrayList<>(regular);
        for (var owned : contact) {
            var mark = owned.mark();
            if (result.stream().noneMatch(prior -> prior.staff().index() == owned.staff().index()
                    && prior.staff().count() == owned.staff().count()
                    && prior.mark().kind() == mark.kind()
                    && prior.mark().left() < mark.right() && prior.mark().right() > mark.left()
                    && prior.mark().top() < mark.bottom() && prior.mark().bottom() > mark.top()))
                result.add(owned);
        }
        return List.copyOf(result);
    }

    HeadReconciliation reconcileStaffContact(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] original,
            int width, int height) {
        if (original == null || gray == null || gray.length != (long) width * height
                || original.length != gray.length) return new HeadReconciliation(notes, List.of());
        var detached = retainStaffContact(detachedPedalMarks(notes, measures, staffs, gray, original, width, height),
                broadPedalType(notes, staffs, gray, original, width, height));
        List<ScoreNoteEvent> kept = null;
        List<OwnedMark> marks = new ArrayList<>(detached);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (!detached.isEmpty() && belongsToPedal(note, measures, detached, width, height)) {
                if (kept == null) kept = new ArrayList<>(notes.subList(0, i));
                continue;
            }
            OwnedMark owner = null;
            boolean splitFlag = note.beamCount() == 2 && note.unbeamedDurationBeats() == 0
                    && note.staffStep() < 0;
            if (note.kind() == ScoreNoteEvent.Kind.PITCHED && note.staffCount() > 1
                    && note.staffIndex() == note.staffCount() - 1 && note.stemDirection() == 0
                    && (splitFlag || note.beamCount() == 0
                            && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE)
                    && note.augmentationDots() == 0 && note.measureIndex() < measures.size()) {
                var measure = measures.get(note.measureIndex());
                float x = width * (measure.left() + (measure.right() - measure.left()) * note.positionInMeasure());
                float y = note.pageY() * height;
                for (var staff : staffs) {
                    float center = (staff.top() + staff.bottom()) * .5f / height;
                    if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()
                            || center < measure.top() || center > measure.bottom()
                            || y < staff.bottom() + .25f * staff.gap()) continue;
                    boolean touching = y <= staff.bottom() + 1.15f * staff.gap();
                    Mark source;
                    Mark decoder;
                    if (splitFlag) {
                        if (original == gray || y < staff.bottom() + 1.35f * staff.gap()
                                || y > staff.bottom() + 4.5f * staff.gap()) continue;
                        source = pedalStartHead(original, width, height, x, y, staff, staffs, measures, true);
                        decoder = source == null ? null
                                : pedalStartHead(gray, width, height, x, y, staff, staffs, measures, true);
                        if (source == null && note.staffStep() <= -5 && note.staffCount() == 2) {
                            source = repeatedPedalTail(original, width, height, x, y, staff, measures);
                            decoder = source == null ? null
                                    : repeatedPedalTail(gray, width, height, x, y, staff, measures);
                        }
                    } else if (touching) {
                        source = staffContactMark(original, width, height, x, y, staff);
                        decoder = original == gray ? source : source == null ? null
                                : staffContactMark(gray, width, height, x, y, staff);
                    } else {
                        if (original == gray || y > staff.bottom() + 7.2f * staff.gap()) continue;
                        source = pedalReleaseHead(original, width, height, x, y, staff, staffs);
                        if (source != null) {
                            decoder = pedalReleaseHead(gray, width, height, x, y, staff, staffs);
                        } else {
                            if (y < staff.bottom() + 2.8f * staff.gap()) continue;
                            source = pedalStartHead(original, width, height, x, y, staff, staffs, measures, false);
                            decoder = source == null ? null
                                    : pedalStartHead(gray, width, height, x, y, staff, staffs, measures, false);
                        }
                    }
                    if (source != null && decoder != null && source.kind() == decoder.kind()
                            && Math.abs(source.left() - decoder.left()) <= 2
                            && Math.abs(source.right() - decoder.right()) <= 2
                            && Math.abs(source.top() - decoder.top()) <= 2
                            && (source.kind() != 2 || Math.abs(source.bottom() - decoder.bottom()) <= 2)) {
                        if (owner != null) {
                            owner = null;
                            break;
                        }
                        owner = new OwnedMark(source, staff);
                    }
                }
            }
            if (owner != null) {
                if (kept == null) kept = new ArrayList<>(notes.subList(0, i));
                if (!marks.contains(owner)) marks.add(owner);
            } else if (kept != null) {
                kept.add(note);
            }
        }
        var retained = kept == null ? notes : List.copyOf(kept);
        // Additional pairs are notation evidence only. Never let them erase a sounding attack.
        var pairs = pairedPedals(retained, measures, staffs, gray, original, width, height);
        var scripts = scriptPairs(measures, staffs, gray, original, width, height);
        return new HeadReconciliation(retained, retainStaffContact(retainStaffContact(pairs, scripts), marks));
    }

    /** Historic script is often split into curls or touches the note above it. Search under
     * the first bass attack and require a distinct eight-petal release on the same baseline. */
    private List<OwnedMark> pairedPedals(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || staffs.size() > 512 || measures.size() > 2048) return List.of();
        var bass = new TreeMap<Integer, ScoreNoteEvent>();
        for (var n : notes) {
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.measureIndex() < 0 || n.measureIndex() >= measures.size()
                    || (n.articulations() & NoteOrnament.GRACE) != 0) continue;
            bass.merge(n.measureIndex(), n, (a, b) -> {
                if (Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .012f)
                    return a.pageY() >= b.pageY() ? a : b;
                return a.positionInMeasure() < b.positionInMeasure() ? a : b;
            });
        }
        var pairs = new ArrayList<OwnedMark>();
        var components = new PrintedInkComponents();
        long budget = 1_500_000;
        for (var n : bass.values()) {
            var bar = measures.get(n.measureIndex());
            float x = width * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left()));
            float y = height * n.pageY();
            for (var staff : staffs) {
                float g = staff.gap(), center = (staff.top() + staff.bottom()) * .5f / height;
                if (staff.index() != 1 || staff.count() != 2 || !(g >= 12 && g <= 30)
                        || center < bar.top() || center > bar.bottom() || y < staff.bottom() - 1.6f * g
                        || y > staff.bottom() + 4.5f * g) continue;
                int l = Math.max(0, Math.round(x - 1.4f * g)), r = Math.min(width, Math.round(bar.right() * width + g));
                int t = Math.round(y + .66f * g), b = Math.min(height, Math.round(y + 3.5f * g));
                if (t < 0 || b <= t || r - l < 5 * g || r - l > 28 * g) continue;
                budget -= (long) (b - t) * (r - l);
                if (budget < 0) return List.copyOf(pairs);
                Mark word = null, star = null;
                for (var m : detect(raw, width, height, l, t, r, b, g, components, .36f)) {
                    float h = m.bottom - m.top, w = m.right - m.left;
                    if (m.kind == 1 && h >= 1.55f * g && h <= 2.4f * g && w >= 1.35f * h && w <= 1.8f * h
                            && x - m.left >= .2f * w && x - m.left <= .45f * w) {
                        var bounds = new PortableNoteOrnaments.Bounds(m.left, m.top, m.right, m.bottom);
                        var corrected = templates.templateMatch(gray, width, bounds);
                        if (corrected.kind() == 1 && corrected.score() >= .26f && corrected.margin() >= .12f)
                            word = m;
                    } else if (m.kind == 2 && m.score >= .49f && h >= 1.45f * g && h <= 2.1f * g
                            && Math.abs(w - h) < .16f * g && m.left > x + 2.5f * g) {
                        var release = splitRelease(raw, gray, width, height, (m.left + m.right) * .5f,
                                (m.top + m.bottom) * .5f, g);
                        if (release == null) continue;
                        if (star != null) {
                            star = null;
                            break;
                        }
                        star = release;
                    }
                }
                if (word != null && star != null && word.right < star.left
                        && Math.abs(word.bottom - star.bottom) <= .6f * g) {
                    pairs.add(new OwnedMark(word, staff, star));
                    pairs.add(new OwnedMark(star, staff, word));
                }
                break;
            }
        }
        return List.copyOf(pairs);
    }

    private static boolean belongsToPedal(ScoreNoteEvent note, List<MeasureRegion> measures,
            List<OwnedMark> marks, int width, int height) {
        if (note.stemDirection() != 0 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.measureIndex() < 0 || note.measureIndex() >= measures.size()) return false;
        var bar = measures.get(note.measureIndex());
        float x = width * (bar.left() + note.positionInMeasure() * (bar.right() - bar.left()));
        float y = height * note.pageY();
        for (var owned : marks) {
            var mark = owned.mark();
            if (owned.staff().index() == note.staffIndex() && owned.staff().count() == note.staffCount()
                    && (mark.kind() != 1 || owned.partner() != null || note.augmentationDots() == 1
                        && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE)
                    && x >= mark.left() && x < mark.right() && y >= mark.top() && y < mark.bottom()) return true;
        }
        return false;
    }

    /** A detached eight-petal release can produce several stemless heads, including a false flag. */
    private List<OwnedMark> detachedPedalMarks(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] original, int width, int height) {
        if (gray == original) return List.of();
        var marks = new ArrayList<OwnedMark>();
        for (var note : notes) {
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.staffCount() < 2
                    || note.staffIndex() != note.staffCount() - 1 || note.stemDirection() != 0
                    || (note.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE
                        && (note.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                            || note.beamCount() != 0 || note.augmentationDots() != 0 || note.staffStep() >= 0))
                    || note.measureIndex() < 0 || note.measureIndex() >= measures.size()) continue;
            var bar = measures.get(note.measureIndex());
            float x = width * (bar.left() + note.positionInMeasure() * (bar.right() - bar.left()));
            float y = height * note.pageY();
            if (!(x >= 0 && x < width && y >= 0 && y < height)
                    || belongsToPedal(note, measures, marks, width, height)) continue;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (!Float.isFinite(gap) || staff.index() != note.staffIndex() || staff.count() != note.staffCount()
                        || gap < 12 || gap > 30 || y < staff.bottom() - .25f * gap
                        || y > staff.bottom() + 2.5f * gap) continue;
                var mark = splitRelease(original, gray, width, height, x, y, gap, true);
                if (mark != null && mark.top() >= staff.bottom() - .4f * gap)
                    marks.add(new OwnedMark(mark, staff));
            }
        }
        marks.sort(Comparator.comparingDouble((OwnedMark m) -> m.staff().bottom())
                .thenComparingInt(m -> m.mark().left()));
        int releases = marks.size();
        for (int i = 1; i < releases; i++) {
            var prior = marks.get(i - 1);
            var next = marks.get(i);
            if (!prior.staff().equals(next.staff())) continue;
            var word = interveningPedal(original, gray, width, height, prior.mark(), next.mark(), prior.staff().gap());
            if (word != null) marks.add(new OwnedMark(word, prior.staff()));
        }
        return marks;
    }

    private Mark splitRelease(byte[] original, byte[] gray, int width, int height, float x, float y, float gap) {
        return splitRelease(original, gray, width, height, x, y, gap, false);
    }

    private Mark splitRelease(byte[] original, byte[] gray, int width, int height,
            float x, float y, float gap, boolean detached) {
        for (int radius = Math.round(.63f * gap); radius <= Math.round(.8f * gap); radius++) {
            int outer = Math.round(radius * 1.26f);
            for (int cy = Math.round(y - .35f * gap); cy <= Math.round(y + .78f * gap); cy++) {
                if (cy < outer || cy + outer >= height) continue;
                for (int cx = Math.round(x - .45f * gap); cx <= Math.round(x + .45f * gap); cx++) {
                    if (cx < outer || cx + outer >= width
                            || !alignedPetals(original, gray, width, cx, cy, radius, detached)) continue;
                    var bounds = new PortableNoteOrnaments.Bounds(cx - outer, cy - outer, cx + outer + 1, cy + outer + 1);
                    var match = templates.templateMatch(original, width, bounds);
                    var corrected = templates.templateMatch(gray, width, bounds);
                    if (match.kind() == 2 && corrected.kind() == 2
                            && match.score() >= .42f && corrected.score() >= .32f)
                        return new Mark(2, cx - outer, cy - outer, cx + outer + 1, cy + outer + 1, match.score());
                }
            }
        }
        return null;
    }

    // Small engraving rotations can shift every petal by one ray. Require the same
    // phase on both rasters and keep the independent template checks above.
    static boolean alignedPetals(byte[] original, byte[] gray, int width,
            int cx, int cy, int radius, boolean detached) {
        if (eightPetals(original, width, cx, cy, radius) && eightPetals(gray, width, cx, cy, radius))
            return true;
        if (!detached) return false;
        for (int phase = -1; phase <= 1; phase += 2)
            if (eightPetals(original, width, cx, cy, radius, phase)
                    && eightPetals(gray, width, cx, cy, radius, phase)) return true;
        return false;
    }

    static boolean eightPetals(byte[] ink, int width, int cx, int cy, int radius) {
        return eightPetals(ink, width, cx, cy, radius, 0);
    }

    static boolean eightPetals(byte[] ink, int width, int cx, int cy, int radius, int phase) {
        for (int i = 0; i < RosetteRays.COUNT; i += 6) {
            int ray = Math.floorMod(i + phase, RosetteRays.COUNT);
            int x = cx + Math.round(radius * RosetteRays.X[ray]);
            int y = cy + Math.round(radius * RosetteRays.Y[ray]);
            int value = ink[y * width + x] & 255;
            if (i % 12 == 0 ? value > 165 : value < 174) return false;
        }
        return true;
    }

    /** Between consecutive releases, a dotted whole-head can be the final loop of "Ped.". */
    private Mark interveningPedal(byte[] original, byte[] gray, int width, int height,
            Mark left, Mark right, float gap) {
        int from = left.right(), to = right.left();
        if (to - from < 2.7f * gap || to - from > 5.5f * gap
                || Math.abs(left.bottom() - right.bottom()) > gap) return null;
        int top = Math.max(0, Math.round(Math.min(left.top(), right.top()) - gap));
        int bottom = Math.min(height, Math.round(Math.max(left.bottom(), right.bottom()) + gap));
        var components = new PrintedInkComponents();
        var parts = pedalScriptParts(original, width, from, top, to, bottom, gap, components);
        if (parts.size() != 1) return null;
        var body = parts.get(0);
        var periods = new ArrayList<Part>();
        if (!components.scan(original, width, body.r, body.b - Math.round(.55f * gap), to, body.b + 1, 175,
                (l, t, r, b, n) -> {
                    if (l - body.r <= .25f * gap && r - l >= .18f * gap && r - l <= .45f * gap
                            && b - t >= .18f * gap && b - t <= .45f * gap && n >= .5f * (r - l) * (b - t))
                        periods.add(new Part(l, t, r, b, n));
                    return periods.size() <= 1;
                }) || periods.size() != 1) return null;
        var candidate = new Mark(1, body.l, body.t, periods.get(0).r, body.b, 0);
        if (!hasPedalPeriod(gray, width, candidate, gap, components)) return null;
        var bounds = new PortableNoteOrnaments.Bounds(body.l, body.t, candidate.right(), body.b);
        var source = templates.templateMatch(original, width, bounds);
        var corrected = templates.templateMatch(gray, width, bounds);
        if (source.kind() != 1 || corrected.kind() != 1 || source.score() < .38f
                || corrected.score() < .30f || Math.min(source.margin(), corrected.margin()) < .22f) return null;
        return new Mark(1, body.l, body.t, candidate.right(), body.b, source.score());
    }

    /** A whole-head candidate can sit in the lower petals of a detached pedal release. */
    private Mark pedalReleaseHead(byte[] ink, int width, int height, float x, float y,
            PlayingTechniqueDetector.Staff staff, List<PlayingTechniqueDetector.Staff> staffs) {
        float gap = staff.gap();
        if (gap < 8 || gap > 30 || y < staff.bottom() + 1.2f * gap) return null;
        int left = Math.max(0, Math.round(x - 1.55f * gap));
        int right = Math.min(width, Math.round(x + 1.55f * gap));
        int top = Math.max(Math.round(staff.bottom() + .45f * gap), Math.round(y - 1.8f * gap));
        int bottom = Math.min(height, Math.round(y + 1.4f * gap));
        for (var other : staffs)
            if (other.top() > staff.bottom())
                bottom = Math.min(bottom, Math.round(other.top() - .6f * gap));
        if (left >= right || top >= bottom) return null;

        int scanBottom = bottom;
        var owner = new Mark[1];
        boolean complete = new PrintedInkComponents().scan(
                ink, width, left, top, right, scanBottom, 175, (l, t, r, b, count) -> {
                    if (l <= left || r >= right || t <= top || b >= scanBottom
                            || x < l + .24f * (r - l) || x > l + .76f * (r - l)
                            || y < t + .14f * (b - t) || y > t + .88f * (b - t)) return true;
                    var mark = pedalReleaseRosette(ink, width, gap, l, t, r, b);
                    if (mark == null) return true;
                    if (owner[0] != null) return false;
                    owner[0] = mark;
                    return true;
                });
        return complete ? owner[0] : null;
    }

    private Mark pedalReleaseRosette(byte[] ink, int width, float gap, int l, int t, int r, int b) {
        int h = b - t, w = r - l;
        if (h < gap * 1.55f || h > gap * 2.55f || w < h * .78f || w > h * 1.18f
                || !isPedalRosette(ink, width, l, t, r, b)) return null;
        var match = templates.templateMatch(ink, width, new PortableNoteOrnaments.Bounds(l, t, r, b));
        return match.kind() == 2 && match.score() >= .44f && match.margin() >= .27f
                ? new Mark(2, l, t, r, b, match.score()) : null;
    }

    /** An ornate script below the bass staff can have its first curl labelled a note. */
    // A stemless flag pair may occupy the lowercase d of a printed pedal
    // instruction. Require another independent copy with the same capital.
    Mark repeatedPedalTail(byte[] ink, int width, int height, float x, float y,
            PlayingTechniqueDetector.Staff staff, List<MeasureRegion> measures) {
        float gap = staff.gap();
        if (gap < 12 || gap > 28) return null;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        int left = width, right = 0;
        for (var m : measures) {
            if (center < m.top() || center > m.bottom()) continue;
            left = Math.min(left, Math.round(m.left() * width));
            right = Math.max(right, Math.round(m.right() * width));
        }
        if (left >= right || right - left > 6000) return null;
        int top = Math.max(0, Math.round(y - 2.5f * gap));
        int bottom = Math.min(height, Math.round(y + 1.6f * gap));
        var components = new PrintedInkComponents();
        var parts = new ArrayList<Part>();
        if (!components.scan(ink, width, Math.max(0, left), top, Math.min(width, right), bottom, 175,
                (l,t,r,b,count) -> {
                    int w = r-l, h = b-t;
                    if (t > top && b < bottom && h >= 1.6f*gap && h <= 2.5f*gap
                            && w >= 1.35f*h && w <= 1.7f*h && count >= .32f*w*h && count <= .55f*w*h)
                        parts.add(new Part(l,t,r,b,count));
                    return parts.size() <= 16;
                })) return null;
        for (var target : parts) {
            int w = target.r-target.l, h = target.b-target.t;
            if (x < target.l+.70f*w || x > target.l+.86f*w
                    || y < target.t+.53f*h || y > target.t+.8f*h
                    || !pedalCurls(ink,width,target,components,.46f)) continue;
            var mark = templates.templateMatch(ink, width,
                    new PortableNoteOrnaments.Bounds(target.l, target.t, target.r, target.b));
            if (mark.kind() != 1 || mark.score() < .4f || mark.margin() < .13f) continue;
            for (var peer : parts) {
                if (Math.abs(peer.l-target.l) < 5*gap || Math.abs(peer.t-target.t) > gap
                        || !pedalCurls(ink,width,peer,components,.46f)
                        || scriptAgreement(ink,width,peer,target) < .83f) continue;
                return new Mark(1,target.l,target.t,target.r,target.b,mark.score());
            }
        }
        return null;
    }

    private Mark pedalStartHead(byte[] ink, int width, int height, float x, float y,
            PlayingTechniqueDetector.Staff staff, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, boolean requireConnected) {
        float gap = staff.gap();
        if (gap < 12 || gap > 28) return null;
        int top = Math.max(0, Math.round(y - 1.45f * gap));
        int bottom = Math.min(height, Math.round(y + 2.4f * gap));
        for (var other : staffs) {
            if (other.top() > staff.bottom())
                bottom = Math.min(bottom, Math.round(other.top() - .6f * gap));
        }
        if (bottom <= top || y >= bottom) return null;
        var components = new PrintedInkComponents();
        var targetParts = pedalScriptParts(ink, width, Math.max(0, Math.round(x - 1.65f * gap)), top,
                Math.min(width, Math.round(x + 3.7f * gap)), bottom, gap, components);
        Part target = null;
        for (var part : targetParts) {
            int w = part.r - part.l, h = part.b - part.t;
            if (x < part.l + .18f * w || x > part.l + .36f * w
                    || y < part.t + .12f * h || y > part.t + .45f * h) continue;
            if (target != null) return null;
            target = part;
        }
        if (target == null) return null;
        var match = templates.templateMatch(ink, width,
                new PortableNoteOrnaments.Bounds(target.l, target.t, target.r, target.b));
        if (match.kind() != 1 || match.score() < .40f || match.margin() < .13f) return null;
        if (match.score() >= .42f && connectedScript(ink, width, target, components))
            return new Mark(1, target.l, target.t, target.r, target.b, match.score());
        if (requireConnected) return null;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        int left = width, right = 0;
        for (var measure : measures) {
            if (center < measure.top() || center > measure.bottom()) continue;
            left = Math.min(left, Math.round(measure.left() * width - gap));
            right = Math.max(right, Math.round(measure.right() * width + gap));
        }
        if (right <= left) return null;
        for (var prior : pedalScriptParts(ink, width, Math.max(0, left), top,
                Math.min(width, right), bottom, gap, components)) {
            if (Math.abs(prior.l - target.l) < 5 * gap
                    || Math.abs(prior.t - target.t) > 1.2f * gap
                    || !hasOrnatePedalCurls(ink, width, prior, components)
                    || !repeatedPedalInk(ink, width, prior, target)) continue;
            return new Mark(1, target.l, target.t, target.r, target.b, match.score());
        }
        return null;
    }

    /** A fused period leaves one compact word. Check both the capital and the lowercase d
     * independently of the note mask, including their enclosed counters. */
    private static boolean connectedScript(byte[] ink, int width, Part word, PrintedInkComponents components) {
        int w = word.r - word.l, h = word.b - word.t;
        if (w < 1.35f * h || w > 1.56f * h) return false;
        int waist = (word.t + Math.round(.61f * h)) * width + word.l;
        int period = (word.t + Math.round(.9f * h)) * width + word.l + Math.round(.94f * w);
        if ((ink[waist + Math.round(.15f * w)] & 255) < 175
                || (ink[waist + Math.round(.30f * w)] & 255) > 165
                || (ink[period] & 255) > 165) return false;
        byte[] paper = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                paper[y * w + x] = (byte) ((ink[(word.t + y) * width + word.l + x] & 255) >= 165 ? 0 : 255);
        int[] counters = new int[2];
        components.scan(paper, w, 0, 0, w, h, 145, (l, t, r, b, count) -> {
            if (l == 0 || t == 0 || r == w || b == h || count < .006f * w * h || count > .04f * w * h)
                return true;
            float cx = (l + r) * .5f / w, cy = (t + b) * .5f / h;
            if (cx > .25f && cx < .40f && cy < .27f) counters[0]++;
            if (cx > .70f && cx < .86f && cy > .53f && cy < .80f) counters[1]++;
            return true;
        });
        return counters[0] == 1 && counters[1] == 1;
    }

    private static List<Part> pedalScriptParts(byte[] ink, int width, int left, int top,
            int right, int bottom, float gap, PrintedInkComponents components) {
        var parts = new ArrayList<Part>();
        boolean complete = components.scan(ink, width, left, top, right, bottom, 175, (l, t, r, b, pixels) -> {
            int w = r - l, h = b - t;
            if (l > left && r < right && t > top && b < bottom
                    && h >= 1.6f * gap && h <= 2.65f * gap && w >= 1.27f * h && w <= 1.7f * h
                    && pixels >= .35f * w * h && pixels <= .62f * w * h)
                parts.add(new Part(l, t, r, b, pixels));
            return parts.size() <= 24;
        });
        return complete ? parts : List.of();
    }

    private static boolean repeatedPedalInk(byte[] ink, int width, Part prior, Part target) {
        return scriptAgreement(ink, width, prior, target) >= .88f;
    }

    private static float scriptAgreement(byte[] ink, int width, Part prior, Part target) {
        int total = 0, common = 0;
        for (int y = 0; y < 18; y++) {
            int rowA = (prior.t + (2 * y + 1) * (prior.b - prior.t) / 36) * width + prior.l;
            int rowB = (target.t + (2 * y + 1) * (target.b - target.t) / 36) * width + target.l;
            for (int x = 0; x < 24; x++) {
                boolean a = (ink[rowA + (2 * x + 1) * (prior.r - prior.l) / 48] & 255) < 175;
                boolean b = (ink[rowB + (2 * x + 1) * (target.r - target.l) / 48] & 255) < 175;
                if (a) total++;
                if (b) total++;
                if (a && b) common++;
            }
        }
        return total == 0 ? 0 : 2f * common / total;
    }

    private Mark staffContactMark(byte[] raster, int width, int height,
            float x, float y, PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        if (gap < 8 || gap > 30) return null;
        var rules = PrintedDirectionStaff.printedRules(raster, width, height, x, staff.bottom(), gap);
        if (rules == null)
            rules = PrintedDirectionStaff.printedRules(raster, width, height, x - 2 * gap, staff.bottom(), gap);
        if (rules == null) return null;
        float floor = rules[0];
        gap = rules[1];
        if (y < floor + .28f * gap || y > floor + 1.05f * gap) return null;
        int left = Math.max(0, Math.round(x - 1.5f * gap));
        int right = Math.min(width, Math.round(x + 3.4f * gap));
        int bottom = Math.min(height, Math.round(floor + 2.75f * gap));
        var components = new PrintedInkComponents();
        for (int top = Math.round(floor + .15f * gap); top <= Math.round(floor + .27f * gap); top++) {
            for (var mark : detect(raster, width, height, left, top, right, bottom, gap, components, .56f)) {
                float position = (x - mark.left()) / (mark.right() - mark.left());
                if (mark.kind() == 1 && position >= .17f && position <= .50f
                        && y >= mark.top() && y <= mark.top() + .80f * gap
                        && mark.top() <= floor + .34f * gap
                        && hasPedalPeriod(raster, width, mark, gap, components)) return mark;
            }
        }
        return null;
    }

    private static boolean hasPedalPeriod(
            byte[] gray, int width, Mark mark, float gap, PrintedInkComponents components) {
        boolean[] found = {false};
        return components.scan(gray, width, mark.left(), mark.top(), mark.right(), mark.bottom(), 175,
                (l, t, r, b, ink) -> {
                    if (r >= mark.right() - gap * .2f && t >= mark.bottom() - gap * .55f
                            && r - l <= gap * .44f && b - t <= gap * .44f
                            && ink >= gap * gap * .02f) found[0] = true;
                    return true;
                }) && found[0];
    }

    List<OwnedMark> detect(
            List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,
            int width,
            int height) {
        if (gray == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || staffs.size() > 512) return List.of();
        var result = new ArrayList<OwnedMark>();
        var pairs = new IdentityHashMap<Mark, Mark>();
        var components = new PrintedInkComponents();
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!Float.isFinite(gap)
                    || gap < 6
                    || gap > Math.min(width, height) / 8f
                    || !Float.isFinite(staff.top() + staff.bottom())
                    || staff.top() >= staff.bottom()
                    || staff.index() < 0
                    || staff.count() <= staff.index()) continue;
            if (StaffPitchTrack.forPrintedSlurs(
                            gray, width, height, staff.top(), staff.bottom(), gap)
                    == null) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height, left = 1, right = 0;
            for (var measure : measures)
                if (center >= measure.top() && center <= measure.bottom()) {
                    left = Math.min(left, measure.left());
                    right = Math.max(right, measure.right());
                }
            if (right <= left) continue;
            int top = Math.max(0, (int) (staff.bottom() + gap * .6f)),
                    bottom = Math.min(height, (int) Math.ceil(staff.bottom() + gap * 8));
            for (var other : staffs)
                if (other.top() > staff.bottom())
                    bottom = Math.min(bottom, (int) (other.top() - gap * .6f));
            int x0 = Math.max(0, (int) (left * width - gap * 2)),
                    x1 = Math.min(width, (int) Math.ceil(right * width + gap * 2));
            for (var mark : detect(gray, width, height, x0, top, x1, bottom, gap, components, .60f, pairs))
                result.add(new OwnedMark(mark, staff, pairs.get(mark)));
        }
        return List.copyOf(result);
    }

    List<Mark> detect(
            byte[] gray,
            int width,
            int height,
            int left,
            int top,
            int right,
            int bottom,
            float gap) {
        return detect(gray, width, height, left, top, right, bottom, gap, new PrintedInkComponents());
    }

    private List<Mark> detect(byte[] gray, int width, int height, int left, int top, int right,
            int bottom, float gap, PrintedInkComponents components) {
        return detect(gray, width, height, left, top, right, bottom, gap, components, .60f);
    }

    private List<Mark> detect(byte[] gray, int width, int height, int left, int top, int right,
            int bottom, float gap, PrintedInkComponents components, float minimumScore) {
        return detect(gray, width, height, left, top, right, bottom, gap, components, minimumScore, null);
    }

    private List<Mark> detect(byte[] gray, int width, int height, int left, int top, int right,
            int bottom, float gap, PrintedInkComponents components, float minimumScore, Map<Mark, Mark> pairs) {
        if (gray == null
                || gray.length != (long) width * height
                || width < 1
                || height < 1
                || !Float.isFinite(gap)
                || gap < 6
                || left < 0
                || top < 0
                || right > width
                || bottom > height
                || left >= right
                || top >= bottom) return List.of();
        int w = right - left, h = bottom - top;
        if ((long) w * h > 2000000) return List.of();
        var parts = new ArrayList<Part>();
        boolean complete = components.scan(gray, width, left, top, right, bottom, 175,
                (l, t, r, b, count) -> {
                    if (count >= 2 && r - l - 1 < gap * 5 && b - t - 1 < gap * 3)
                        parts.add(new Part(l, t, r, b, count));
                    return parts.size() <= 4096;
                });
        if (!complete) return List.of();
        // The paired scan uses the original component bounds and verifies the second raster
        // independently. Reserve the expensive inset search for standalone template recognition.
        boolean align = minimumScore >= .45f;
        var marks = new ArrayList<Mark>();
        if (parts.isEmpty()) return List.of();
        float reachX = gap * .65f, reachY = gap * .45f;
        int maxWidth = 0;
        for (var part : parts) maxWidth = Math.max(maxWidth, part.r - part.l);
        // Neighboring left edges can differ by at most one component width plus the gap.
        // The second bound limits the index to one bucket per part on sparse pages.
        int bucketWidth = Math.max((int) Math.ceil(maxWidth + (double) reachX),
                (w + parts.size() - 1) / parts.size());
        int[] first = new int[(w - 1) / bucketWidth + 1], next = new int[parts.size()];
        Arrays.fill(first, -1);
        for (int i = 0; i < parts.size(); i++) {
            int bucket = (parts.get(i).l - left) / bucketWidth;
            next[i] = first[bucket];
            first[bucket] = i;
        }
        int[] group = new int[parts.size()];
        boolean[] grouped = new boolean[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            if (grouped[i]) continue;
            int size = 1;
            group[0] = i;
            grouped[i] = true;
            int l = width, r = 0, t = height, b = 0;
            for (int p = 0; p < size; p++) {
                var a = parts.get(group[p]);
                l = Math.min(l, a.l);
                r = Math.max(r, a.r);
                t = Math.min(t, a.t);
                b = Math.max(b, a.b);
                int home = (a.l - left) / bucketWidth;
                for (int bin = Math.max(0, home - 1); bin <= Math.min(first.length - 1, home + 1); bin++) {
                    for (int j = first[bin]; j >= 0; j = next[j]) {
                        if (grouped[j]) continue;
                        var other = parts.get(j);
                        if (a.l - other.r > reachX || other.l - a.r > reachX
                                || a.t - other.b > reachY || other.t - a.b > reachY) continue;
                        grouped[j] = true;
                        group[size++] = j;
                    }
                }
            }
            // The top edge of the search band may clip a low note and its ledger.
            // Separate it only across a clear horizontal strip above a complete word.
            if (minimumScore >= .60f && size == 2 && t == top && b - t > 3 * gap) {
                var firstPart = parts.get(group[0]);
                var secondPart = parts.get(group[1]);
                var body = firstPart.t > secondPart.t ? firstPart : secondPart;
                var head = firstPart == body ? secondPart : firstPart;
                int bh = body.b - body.t, bw = body.r - body.l;
                if (body.t - head.b >= .28f * gap && head.l >= body.l && head.r <= body.r
                        && bh >= 1.6f * gap && bh <= 2.6f * gap && bw > 1.4f * bh && bw < 2 * bh) {
                    l = body.l;
                    r = body.r;
                    t = body.t;
                    b = body.b;
                }
            }
            if (b - t < gap * .8f || b - t > gap * 3 || r - l < gap * .7f || r - l > gap * 5)
                continue;
            var match =
                    templates.templateMatch(
                            gray, width, new PortableNoteOrnaments.Bounds(l, t, r, b));
            // Compensate only the antialiased component rim, never relocate the symbol.
            if (align && match.score() >= .45f) {
                int inset = Math.min(3, Math.max(1, Math.round(gap * .18f)));
                for (int dl = 0; dl <= inset; dl++)
                    for (int dt = 0; dt <= inset; dt++)
                        for (int dr = 0; dr <= inset; dr++)
                            for (int db = 0; db <= inset; db++) {
                                if (r - l - dl - dr < gap * .7f || b - t - dt - db < gap * .8f)
                                    continue;
                                var aligned =
                                        templates.templateMatch(
                                                gray,
                                                width,
                                                new PortableNoteOrnaments.Bounds(
                                                        l + dl, t + dt, r - dr, b - db));
                                if (aligned.kind() == match.kind()
                                        && aligned.score() > match.score()) match = aligned;
                            }
            }
            if (align && match.kind() > 0 && match.score() >= .45f && match.score() < .60f) {
                var recovered = contrastMatch(gray, width, l, t, r, b);
                if (recovered.kind() == match.kind()
                        && recovered.score() >= .65f
                        && recovered.margin() >= .10f) match = recovered;
            }
            if (match.kind() > 0 && match.score() >= minimumScore)
                marks.add(new Mark(match.kind(), l, t, r, b, match.score()));
            else if (minimumScore >= .60f && size >= 4 && size <= 6 && match.kind() == 1
                    && match.score() >= .20f && match.margin() >= .15f
                    && fragmentedScript(parts, group, size, l, t, r - l, b - t, gap)) {
                // Some editions omit the terminal dot. Reserve only its blank advance
                // for template comparison and keep the observed bounds for timing.
                int padded = r + Math.round((b - t) * .18f);
                if (padded > right || !clearPaper(gray, width, r, t, padded, b)) continue;
                var full = templates.templateMatch(gray, width,
                        new PortableNoteOrnaments.Bounds(l, t, padded, b));
                if (full.kind() == 1 && full.score() >= .38f && full.margin() >= .28f)
                    marks.add(new Mark(1, l, t, r, b, full.score()));
            }
        }
        if (minimumScore >= .60f) recoverSeparatedPedalGlyphs(gray, width, gap, parts, marks, components);
        if (pairs != null) repeatedScript(gray, width, gap, parts, marks, pairs);
        return List.copyOf(marks);
    }

    // Compact scripts can differ from the broad pedal template. Require a repeated
    // word and two independent release flowers before using their shared outline.
    private void repeatedScript(byte[] ink, int width, float gap, List<Part> parts, List<Mark> marks,
            Map<Mark, Mark> pairs) {
        if (gap < 6 || gap > 24 || parts.size() > 512 || marks.size() < 2 || marks.size() > 64) return;
        var releases = marks.stream().filter(m -> m.kind == 2 && m.bottom - m.top >= 1.35f * gap
                && m.bottom - m.top <= 2.35f * gap && Math.abs(m.right - m.left - m.bottom + m.top) < .3f * gap).toList();
        if (releases.size() < 2) return;
        record Script(Part body, Mark word, Mark release) {}
        var words = new ArrayList<Script>();
        int budget = 32;
        for (var p : parts) {
            int w = p.r - p.l, h = p.b - p.t;
            if (h < 1.7f * gap || h > 2.45f * gap || w < 1.22f * h || w > 1.9f * h
                    || p.ink < .27f * w * h || p.ink > .55f * w * h) continue;
            Mark release = null;
            for (var m : releases) {
                if (m.left < p.r + 2 * gap || Math.abs(m.bottom - p.b) > .5f * gap) continue;
                if (release == null || m.left < release.left) release = m;
            }
            if (release == null || !scriptWaist(ink, width, p)) continue;
            if (--budget < 0) return;
            var hit = templates.templateMatch(ink, width,
                    new PortableNoteOrnaments.Bounds(p.l, p.t, p.r, p.b));
            if (hit.kind() != 1 || hit.score() < .27f || hit.margin() < .08f) continue;
            words.add(new Script(p, new Mark(1, p.l, p.t, p.r, p.b, hit.score()), release));
        }
        for (var first : words) {
            var p = first.body;
            boolean unique = true, repeated = false;
            for (var second : words) {
                if (first == second) continue;
                if (first.release == second.release) {
                    unique = false;
                    break;
                }
                var q = second.body;
                if (Math.abs(p.b - q.b) > gap
                        || (p.l < q.l ? first.release.right >= q.l : second.release.right >= p.l)
                        || Math.abs((p.r - p.l) - (q.r - q.l)) > 2
                        || Math.abs((p.b - p.t) - (q.b - q.t)) > 2
                        || scriptAgreement(ink, width, p, q) < .76f) continue;
                repeated = true;
            }
            if (!unique || !repeated) continue;
            int size = marks.size();
            retainSeparatedGlyph(marks, first.word);
            if (marks.size() > size) {
                pairs.put(first.word, first.release);
                pairs.put(first.release, first.word);
            }
        }
    }

    // Clear paper below the left curl and above the right ascender separates
    // the ornate P and d from a compact row of ordinary letters.
    private static boolean scriptWaist(byte[] ink, int width, Part p) {
        int w = p.r - p.l, h = p.b - p.t;
        int row = p.t + Math.round(.60f * h);
        int left = row * width + p.l;
        int top = (p.t + Math.round(.10f * h)) * width + p.l;
        if ((ink[left + w / 10] & 255) < 210 || (ink[top + w * 9 / 10] & 255) < 210) return false;
        for (int x = w / 5; x <= w * 2 / 5; x++)
            if ((ink[left + x] & 255) < 150) return true;
        return false;
    }

    private static boolean clearPaper(byte[] ink, int width, int l, int t, int r, int b) {
        for (int y = t; y < b; y++)
            for (int x = l; x < r; x++)
                if ((ink[y * width + x] & 255) < 175) return false;
        return true;
    }

    // Require a detached left curl and upper bowl of the capital, a connecting
    // baseline and a tall right ascender. Ordinary separated text lacks the overlaps.
    private static boolean fragmentedScript(List<Part> parts, int[] group, int size, int l, int t,
            int w, int h, float gap) {
        if (h < 1.65f * gap || h > 2.5f * gap || w < 1.45f * h || w > 1.75f * h) return false;
        int mask = 0, strokes = 0;
        for (int i = 0; i < size; i++) {
            var p = parts.get(group[i]);
            if (p.ink <= .012f * gap * gap) continue;
            strokes++;
            float x = (p.l - l) / (float) w, y = (p.t - t) / (float) h;
            float right = (p.r - l) / (float) w, bottom = (p.b - t) / (float) h;
            float density = p.ink / (float) ((p.r - p.l) * (p.b - p.t));
            if (density < .18f || density > .61f) return false;
            if (x == 0 && right < .27f && y < .2f && bottom > .5f && bottom < .8f) mask |= 1;
            if (x > .18f && x < .37f && right > .45f && right < .66f && y == 0
                    && bottom > .32f && bottom < .60f) mask |= 2;
            if (x < .22f && right > .72f && right < .95f && y < .3f && bottom == 1) mask |= 4;
            if (x > .66f && x < .85f && right == 1 && y < .30f && bottom > .8f) mask |= 8;
        }
        return strokes == 4 && mask == 15;
    }

    /** Ornate pedal starts have two upper curls and a separately printed terminal period. */
    private void recoverSeparatedPedalGlyphs(byte[] gray, int width, float gap,
            List<Part> parts, List<Mark> marks, PrintedInkComponents components) {
        int remaining = 64;
        for (var body : parts) {
            int h = body.b - body.t, w = body.r - body.l;
            var release = pedalReleaseRosette(gray, width, gap, body.l, body.t, body.r, body.b);
            if (release != null) {
                retainSeparatedGlyph(marks, release);
                continue;
            }
            if (h < gap * 1.65f || h > gap * 2.45f || w < h * 1.42f || w > h * 1.88f
                    || body.ink < w * h * .31f || body.ink > w * h * .64f) continue;
            if (--remaining < 0) return;
            Part period = null;
            for (var part : parts) {
                int pw = part.r - part.l, ph = part.b - part.t;
                if (part.l < body.r || part.l - body.r > gap * .22f
                        || Math.abs(part.b - body.b) > h * .12f
                        || pw < gap * .21f || ph < gap * .21f || pw > gap * .47f || ph > gap * .47f
                        || Math.abs(pw - ph) > gap * .16f || part.ink < pw * ph * .52f) continue;
                if (period != null) {
                    period = null;
                    break;
                }
                period = part;
            }
            if (period == null || !hasOrnatePedalCurls(gray, width, body, components)) continue;
            var match = templates.templateMatch(gray, width,
                    new PortableNoteOrnaments.Bounds(body.l, body.t, period.r, Math.max(body.b, period.b)));
            if (match.kind() != 1 || match.score() < .36f || match.margin() < .24f) continue;
            retainSeparatedGlyph(marks, new Mark(1, body.l, body.t, period.r,
                    Math.max(body.b, period.b), match.score()));
        }
    }

    private static void retainSeparatedGlyph(List<Mark> marks, Mark candidate) {
        if (marks.stream().noneMatch(mark -> mark.kind() == candidate.kind()
                && mark.left() < candidate.right() && mark.right() > candidate.left()
                && mark.top() < candidate.bottom() && mark.bottom() > candidate.top()))
            marks.add(candidate);
    }

    /** The release flower has eight separated petals around a compact center. */
    static boolean isPedalRosette(byte[] gray, int width, int left, int top, int right, int bottom) {
        float size = Math.min(right - left, bottom - top);
        if (size < 12 || Math.abs((right - left) - (bottom - top)) > size * .19f) return false;
        float cx = (left + right - 1) * .5f, cy = (top + bottom - 1) * .5f;
        boolean[] dark = new boolean[RosetteRays.COUNT];
        int coverage = 0;
        for (int i = 0; i < dark.length; i++) {
            int hits = 0;
            for (int offset = -1; offset <= 1; offset++) {
                float radius = size * (.32f + offset * .02f);
                int x = Math.round(cx + RosetteRays.X[i] * radius);
                int y = Math.round(cy + RosetteRays.Y[i] * radius);
                if ((gray[y * width + x] & 255) < 151) hits++;
            }
            if (hits >= 2) {
                dark[i] = true;
                coverage++;
            }
        }
        int petals = 0, first = -1, prior = -1;
        for (int i = 0; i < dark.length; i++) {
            if (!dark[i] || dark[(i + dark.length - 1) % dark.length]) continue;
            if (first < 0) first = i;
            if (prior >= 0 && (i - prior < 8 || i - prior > 16)) return false;
            prior = i;
            petals++;
        }
        return petals == 8 && first + dark.length - prior >= 8 && first + dark.length - prior <= 16
                && coverage >= 37 && coverage <= 78;
    }

    private static final class RosetteRays {
        static final int COUNT = 96;
        static final float[] X = new float[COUNT], Y = new float[COUNT];

        static {
            for (int i = 0; i < COUNT; i++) {
                double angle = 2 * Math.PI * i / COUNT;
                X[i] = (float) Math.cos(angle);
                Y[i] = (float) Math.sin(angle);
            }
        }
    }

    private static boolean hasOrnatePedalCurls(byte[] gray, int width, Part body,
            PrintedInkComponents components) {
        return pedalCurls(gray, width, body, components, .39f);
    }

    private static boolean pedalCurls(byte[] gray, int width, Part body,
            PrintedInkComponents components, float extent) {
        int w = (int) ((body.r - body.l) * .43f);
        int h = (int) ((body.b - body.t) * extent);
        byte[] paper = new byte[w * h];
        for (int threshold : new int[] {165, 145, 125}) {
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    paper[y * w + x] = (byte) ((gray[(body.t + y) * width + body.l + x] & 255) >= threshold
                            ? 0 : 255);
            var curl = new int[2];
            boolean complete = components.scan(paper, w, 0, 0, w, h, 145, (l, t, r, b, ink) -> {
                if (l == 0 || r == w || t == 0 || b == h || ink < 7 || ink > h * w * .22f) return true;
                float center = (l + r) * .5f / w;
                if (center >= .20f && center <= .43f) curl[0]++;
                if (center >= .50f && center <= .80f) curl[1]++;
                return true;
            });
            if (complete && curl[0] == 1 && curl[1] == 1) return true;
        }
        return false;
    }

    /** A bounded, already shape-supported faded symbol may recover local paper/ink contrast. */
    private PortableOrnamentGlyphs.Match contrastMatch(
            byte[] gray, int width, int left, int top, int right, int bottom) {
        int w = right - left, h = bottom - top, count = w * h;
        int[] tones = new int[256];
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) tones[gray[y * width + x] & 255]++;
        int low = 255, high = 255, total = 0;
        for (int v = 0; v < 256; v++) {
            total += tones[v];
            if (total >= Math.max(4, count * .05)) {
                low = v;
                break;
            }
        }
        total = 0;
        for (int v = 0; v < 256; v++) {
            total += tones[v];
            if (total >= count * .9) {
                high = v;
                break;
            }
        }
        if (low > 175 || high < 200 || high - low < 80)
            return new PortableOrnamentGlyphs.Match(0, 0, 0);
        byte[] normalized = new byte[count];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                normalized[y * w + x] =
                        (byte)
                                Math.max(
                                        0,
                                        Math.min(
                                                255,
                                                Math.round(
                                                        ((gray[(top + y) * width + left + x] & 255)
                                                                        - low)
                                                                * 255f
                                                                / (high - low))));
        return templates.templateMatch(normalized, w, new PortableNoteOrnaments.Bounds(0, 0, w, h));
    }

    /** The period of an engraved Ped. sits next to the connected lowercase body.
     * Recover the ornate capital independently, since it may touch a ledger or stem. */
    static boolean pedalPeriod(byte[] ink, int width, int height, int x, int y, float gap) {
        if (!Float.isFinite(gap) || gap < 10 || gap > 30) return false;
        int left = x - Math.round(3.65f * gap), top = y - Math.round(2.55f * gap);
        int right = x + Math.round(.45f * gap), bottom = y + Math.round(.6f * gap);
        if (left < 0 || top < 0 || right > width || bottom > height) return false;
        var components = new PrintedInkComponents();
        var body = new Part[1];
        if (!components.scan(ink, width, left, top, right, bottom, 165, (l, t, r, b, pixels) -> {
            float w = r - l, h = b - t;
            if (x - r >= 0 && x - r <= .3f * gap && b >= y && b - y < .32f * gap
                    && w >= 1.45f * gap && w <= 2.1f * gap && h >= 1.45f * gap && h <= 2.12f * gap
                    && pixels > .33f * w * h && pixels < .63f * w * h)
                body[0] = new Part(l - Math.round(1.25f * gap), t - Math.round(.5f * gap), r, b, pixels);
            return true;
        }) || body[0] == null || body[0].l < 0 || body[0].t < 0) return false;
        var p = body[0];
        int w = p.r - p.l, h = p.b - p.t;
        int stem = p.l + Math.round(.30f * w), curl = p.l + Math.round(.13f * w);
        int hits = 0;
        for (int row = Math.round(.4f * h); row <= .79f * h; row++) {
            int at = (p.t + row) * width + stem;
            if (Math.min(ink[at] & 255, ink[at + 1] & 255) < 160) hits++;
        }
        if (hits < .29f * h) return false;
        // Both terminals curl left of the capital's stem, leaving the middle open.
        int upper = (p.t + Math.round(.42f * h)) * width + curl;
        int lower = (p.t + Math.round(.85f * h)) * width + curl;
        int mid = (p.t + Math.round(.63f * h)) * width + curl;
        for (int i = -1; i <= 1; i++)
            if ((ink[upper + i] & 255) > 160 || (ink[lower + i] & 255) > 160
                    || (ink[mid + i] & 255) < 180) return false;
        return true;
    }

    /** A historic pedal word may sit well below its attack. Search the bass margin
     * once per system and accept only complete word/release pairs inside a bar. */
    private List<OwnedMark> scriptPairs(List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || measures.isEmpty() || measures.size() > 2048 || staffs.size() > 512)
            return List.of();
        var pairs = new ArrayList<OwnedMark>();
        var components = new PrintedInkComponents();
        long budget = 2_500_000;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.index() != 1 || staff.count() != 2 || !(gap >= 12 && gap <= 30)
                    || !Float.isFinite(staff.top() + staff.bottom()) || staff.top() >= staff.bottom()) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            int left = width, right = 0;
            for (var bar : measures) {
                if (center < bar.top() || center > bar.bottom()) continue;
                left = Math.min(left, Math.round(bar.left() * width - 2 * gap));
                right = Math.max(right, Math.round(bar.right() * width + gap));
            }
            left = Math.max(0, left);
            right = Math.min(width, right);
            int top = Math.max(0, Math.round(staff.bottom() + .28f * gap));
            int bottom = Math.min(height, Math.round(staff.bottom() + 10 * gap));
            for (var other : staffs)
                if (other.top() > staff.bottom())
                    bottom = Math.min(bottom, Math.round(other.top() - gap));
            if (right <= left || bottom <= top) continue;
            budget -= (long) (bottom - top) * (right - left);
            if (budget < 0) break;
            var marks = new ArrayList<Mark>();
            for (var m : detect(raw, width, height, left, top, right, bottom, gap, components, .29f)) {
                int w = m.right - m.left, h = m.bottom - m.top;
                if (m.kind == 1) {
                    if (h < 1.7f * gap || h > 2.65f * gap || w < 1.36f * h || w > 1.72f * h) continue;
                    var bounds = new PortableNoteOrnaments.Bounds(m.left, m.top, m.right, m.bottom);
                    var corrected = templates.templateMatch(gray, width, bounds);
                    if (corrected.kind() == 1 && corrected.score() >= .26f && corrected.margin() >= .10f
                            && (hasPedalPeriod(raw, width, m, gap, components)
                                    && hasPedalPeriod(gray, width, m, gap, components)
                                || m.score >= .33f && corrected.score() >= .30f
                                    && corrected.margin() >= .13f && w >= 3.1f * gap)) marks.add(m);
                } else if (m.kind == 2 && h >= 1.4f * gap && h <= 2.3f * gap && Math.abs(w - h) <= .25f * gap) {
                    var star = pairedRosette(m, raw, gray, width, height, gap);
                    if (star != null) marks.add(star);
                }
            }
            recoverScriptWords(marks, raw, gray, width, height, left, top, right, bottom, gap, components);
            marks.sort(Comparator.comparingInt(Mark::left));
            recoverTouchingReleases(marks, measures, center, raw, gray, width, height, top, bottom, gap);
            for (int i = 1; i < marks.size(); i++) {
                var word = marks.get(i - 1);
                var star = marks.get(i);
                if (word.kind != 1 || star.kind != 2 || star.left - word.right < gap
                        || Math.abs(word.bottom - star.bottom) > 1.7f * gap) continue;
                for (var bar : measures) {
                    if (center < bar.top() || center > bar.bottom() || word.left < bar.left() * width - 1.5f * gap
                            || star.right > bar.right() * width + gap) continue;
                    pairs.add(new OwnedMark(word, staff, star));
                    pairs.add(new OwnedMark(star, staff, word));
                    break;
                }
            }
        }
        return pairs;
    }

    private Mark pairedRosette(Mark mark, byte[] raw, byte[] gray, int width, int height, float gap) {
        int x = (mark.left + mark.right) / 2, y = (mark.top + mark.bottom) / 2;
        int half = Math.round((mark.bottom - mark.top) / 2.52f);
        for (int dr : new int[]{0, -1, 1}) {
            int radius = half + dr, outer = Math.round(radius * 1.26f);
            if (radius < .58f * gap || radius > .87f * gap) continue;
            for (int cy = y - 2; cy <= y + 2; cy++) {
                for (int cx = x - 2; cx <= x + 2; cx++) {
                    if (cx < outer || cy < outer || cx + outer >= width || cy + outer >= height) continue;
                    for (int phase = -2; phase <= 2; phase++) {
                        if (!eightPetals(raw, width, cx, cy, radius, phase)
                                || !eightPetals(gray, width, cx, cy, radius, phase)) continue;
                        var bounds = new PortableNoteOrnaments.Bounds(cx - outer, cy - outer, cx + outer + 1, cy + outer + 1);
                        var corrected = templates.templateMatch(gray, width, bounds);
                        if (corrected.kind() == 2 && corrected.score() >= .24f && corrected.margin() >= .17f)
                            return new Mark(2, cx - outer, cy - outer, cx + outer + 1, cy + outer + 1, mark.score);
                    }
                }
            }
        }
        return null;
    }

    /** A stem or ledger can join the release to a larger component. Search only
     * after a proved word in the same bar, never across the next pedal instruction. */
    private void recoverTouchingReleases(List<Mark> marks, List<MeasureRegion> measures, float center,
            byte[] raw, byte[] gray, int width, int height, int top, int bottom, float gap) {
        if (marks.isEmpty() || marks.size() > 128) return;
        var extra = new ArrayList<Mark>();
        int budget = 150_000;
        for (int i = 0; i < marks.size(); i++) {
            var word = marks.get(i);
            if (word.kind != 1) continue;
            int left = word.right + Math.round(1.8f * gap);
            int right = Math.min(width - 1, word.right + Math.round(32 * gap));
            boolean inside = false;
            for (var bar : measures) {
                if (center < bar.top() || center > bar.bottom()
                        || word.left < bar.left() * width - 1.5f * gap || word.right >= bar.right() * width) continue;
                right = Math.min(right, Math.round(bar.right() * width));
                inside = true;
                break;
            }
            if (!inside) continue;
            if (i + 1 < marks.size()) {
                var next = marks.get(i + 1);
                if (next.kind == 2 && next.left < right) continue;
                right = Math.min(right, next.left - Math.round(gap));
            }
            int y0 = Math.max(top, word.bottom - Math.round(2.7f * gap));
            int y1 = Math.min(bottom - 1, word.bottom + Math.round(.9f * gap));
            if (right < left || y1 < y0) continue;
            budget -= (right - left + 1) * (y1 - y0 + 1);
            if (budget < 0) break;
            var star = touchingRelease(raw, gray, width, height, left, right, y0, y1, gap);
            if (star != null) extra.add(star);
        }
        if (!extra.isEmpty()) {
            marks.addAll(extra);
            marks.sort(Comparator.comparingInt(Mark::left));
        }
    }

    Mark touchingRelease(byte[] raw, byte[] gray, int width, int height,
            int left, int right, int top, int bottom, float gap) {
        if (raw == gray || raw == null || gray == null || width <= 0 || height <= 0
                || raw.length != (long) width * height || gray.length != raw.length
                || !(gap >= 12 && gap <= 30)) return null;
        int margin = Math.round(1.15f * gap);
        Mark best = null;
        int seeds = 0;
        for (int y = Math.max(top, margin); y <= Math.min(bottom, height - margin - 1); y++) {
            column: for (int x = Math.max(left, margin); x <= Math.min(right, width - margin - 1); x++) {
                int p = y * width + x;
                if ((raw[p] & 255) > 145 || (gray[p] & 255) > 145) continue;
                if (best != null && Math.abs(x - (best.left + best.right) / 2) < .5f * gap
                        && Math.abs(y - (best.top + best.bottom) / 2) < .5f * gap) continue;
                if (++seeds > 4096) return null;
                for (int r = Math.round(.65f * gap); r <= Math.round(.82f * gap); r++) {
                    int outer = Math.round(r * 1.26f);
                    if (outer > margin) continue;
                    for (int phase = -2; phase <= 2; phase++) {
                        if (!eightPetals(raw, width, x, y, r, phase)
                                || !eightPetals(gray, width, x, y, r, phase)) continue;
                        var bounds = new PortableNoteOrnaments.Bounds(x - outer, y - outer, x + outer + 1, y + outer + 1);
                        var a = templates.templateMatch(raw, width, bounds);
                        var b = templates.templateMatch(gray, width, bounds);
                        if (a.kind() != 2 || b.kind() != 2 || a.score() < .37f || b.score() < .32f
                                || Math.min(a.margin(), b.margin()) < .20f) continue;
                        if (best != null) return null;
                        best = new Mark(2, x - outer, y - outer, x + outer + 1, y + outer + 1, a.score());
                        continue column;
                    }
                }
            }
        }
        return best;
    }

    /** In ornate Ped. text the capital may merge with a shaft or accidental. The final
     * letter still locates the word. Compare the entire imprint against an independently
     * accepted word on this staff; a recovered match is never a seed for another match. */
    static void recoverScriptWords(List<Mark> marks, byte[] raw, byte[] gray, int width, int height,
            int left, int top, int right, int bottom, float gap, PrintedInkComponents components) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || left < 0 || top < 0 || right > width || bottom > height
                || left >= right || top >= bottom || !(gap >= 12 && gap <= 30) || marks.size() > 128) return;
        var seeds = marks.stream().filter(m -> m.kind == 1 && m.left >= left && m.right <= right
                && m.top >= top && m.bottom <= bottom && m.bottom - m.top >= 1.7f * gap
                && m.bottom - m.top <= 2.65f * gap && m.right - m.left >= 2.6f * gap
                && m.right - m.left <= 4.4f * gap).toList();
        if (seeds.isEmpty() || seeds.size() > 16) return;
        var tails = new ArrayList<Part>();
        if (!components.scan(raw, width, left, top, right, bottom, 165, (l, t, r, b, ink) -> {
            int w = r - l, h = b - t;
            if (h >= 1.45f * gap && h <= 2.12f * gap && w >= gap && w <= 2.4f * gap
                    && ink >= .29f * w * h && ink <= .68f * w * h
                    && marks.stream().noneMatch(m -> m.left < r && l < m.right && m.top < b && t < m.bottom))
                tails.add(new Part(l, t, r, b, ink));
            return tails.size() <= 48;
        })) return;
        int budget = 2400;
        for (var tail : tails) {
            Mark best = null;
            float confidence = 0;
            for (var word : seeds) {
                int w = word.right - word.left, h = word.bottom - word.top;
                if (Math.abs(tail.b - word.bottom) > 3.8f * gap
                        || Math.abs(tail.b - tail.t - h * .77f) > gap * .21f) continue;
                var prior = new Part(word.left, word.top, word.right, word.bottom, 0);
                // The period may be detached or touch the lowercase d.
                for (int period : new int[]{0, Math.round(w * .13f)}) {
                    int base = tail.r + period - w;
                    for (int dx = -2; dx <= 2; dx++) {
                        int x = base + dx;
                        if (x < left || x + w > right) continue;
                        for (int dy = -2; dy <= 2; dy++) {
                            if (--budget < 0) return;
                            int y = tail.b + dy - h;
                            if (y < top || y + h > bottom) continue;
                            int dot = (y + Math.round(.91f * h)) * width + x + Math.round(.93f * w);
                            if (!periodCore(raw, width, dot) || !periodCore(gray, width, dot)) continue;
                            var target = new Part(x, y, x + w, y + h, 0);
                            float a = scriptAgreement(raw, width, prior, target);
                            if (a < .88f) continue;
                            float b = scriptAgreement(gray, width, prior, target);
                            if (b < .86f || a + b <= confidence) continue;
                            confidence = a + b;
                            best = new Mark(1, x, y, x + w, y + h, word.score * Math.min(a, b));
                        }
                    }
                }
            }
            if (best != null) retainSeparatedGlyph(marks, best);
        }
    }

    private static boolean periodCore(byte[] ink, int width, int dot) {
        int hits = 0;
        for (int j = -1; j <= 1; j++)
            for (int i = -1; i <= 1; i++)
                if ((ink[dot + j * width + i] & 255) < 145) hits++;
        return hits >= 6;
    }

    // Large pedal type can occupy the full space below the bass. Establish
    // release ownership from a complete eight-petal profile, then use the
    // repeated script on that same baseline to disambiguate its small loops.
    private List<OwnedMark> broadPedalType(List<ScoreNoteEvent> notes,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        if (width <= 0 || height <= 0 || gray == raw || staffs.size() > 512 || notes.size() < 4) return List.of();
        var marks = new ArrayList<OwnedMark>();
        var scanner = new PrintedInkComponents();
        long budget = 4_000_000;
        for (var staff : staffs) {
            float g = staff.gap();
            if (staff.count() != 2 || staff.index() != 1 || !(g >= 10 && g <= 30)) continue;
            int top = Math.max(0, Math.round(staff.bottom()));
            int bottom = Math.min(height, Math.round(staff.bottom() + 7.5f * g));
            if (bottom <= top || notes.stream().noneMatch(n -> n.staffCount() == 2 && n.staffIndex() == 1
                    && n.stemDirection() == 0 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && n.pageY() * height >= top && n.pageY() * height < bottom)) continue;
            budget -= (long) width * (bottom - top);
            if (budget < 0) break;
            var releases = new ArrayList<Mark>();
            var words = new ArrayList<Part>();
            scanner.scan(raw, width, 0, top, width, bottom, 165, (l,t,r,b,ink) -> {
                int w = r - l, h = b - t;
                if (h < 1.65f * g || h > 2.65f * g || w < 1.70f * g || w > 4.2f * g
                        || ink < .29f * w * h || ink > .80f * w * h) return true;
                if (Math.abs(w - h) <= .2f * h) {
                    var box = new PortableNoteOrnaments.Bounds(l,t,r,b);
                    var match = templates.templateMatch(raw, width, box);
                    if (match.kind() != 2 || match.score() < .40f) return true;
                    var other = templates.templateMatch(gray, width, box);
                    if (other.kind() != 2 || other.score() < .40f
                            || !radialRelease(raw, gray, width, l, t, r, b)) return true;
                    releases.add(new Mark(2, l,t,r,b,match.score()));
                } else if (w >= 1.34f * h && w <= 1.92f * h && t > top && b < bottom)
                    words.add(new Part(l,t,r,b,ink));
                return releases.size() < 64 && words.size() < 96;
            });
            for (var release : releases) marks.add(new OwnedMark(release, staff));
            if (releases.size() < 2 || words.size() < 3) continue;
            for (var word : words) {
                Mark next = null;
                for (var r : releases)
                    if (r.left() >= word.r && r.left() - word.r < 5 * g
                            && Math.abs(word.b - r.bottom()) < 1.25f * g
                            && (next == null || next.left() > r.left())) next = r;
                if (next == null) continue;
                int copies = 0;
                for (var peer : words)
                    if (peer != word && Math.abs(peer.b - word.b) < 1.7f * g
                            && similarScript(raw, width, word, peer) && similarScript(gray, width, word, peer)
                            && ++copies == 2) break;
                if (copies >= 2) marks.add(new OwnedMark(
                        new Mark(1,word.l,word.t,word.r,word.b,.6f), staff, next));
            }
        }
        return marks;
    }

    private static boolean similarScript(byte[] ink, int width, Part a, Part b) {
        if (Math.abs((a.b - a.t) - (b.b - b.t)) > 3
                || Math.abs((a.r - a.l) - (b.r - b.l)) > 9) return false;
        int w = Math.min(a.r - a.l, b.r - b.l), h = Math.min(a.b - a.t, b.b - b.t);
        int same = 0;
        for (int i = 0; i < h; i++) for (int j = 0; j < w; j++) {
            int first = ink[(a.t + i) * width + a.l + j] & 255;
            int second = ink[(b.t + i) * width + b.l + j] & 255;
            if (Math.abs(first - second) < 85) same++;
        }
        return same > w * h * .72f;
    }

    private static boolean radialRelease(byte[] a, byte[] b, int width, int left, int top, int right, int bottom) {
        if (isPedalRosette(a, width, left, top, right, bottom)
                && isPedalRosette(b, width, left, top, right, bottom)) return true;
        int size = Math.min(right - left, bottom - top);
        for (int r = Math.round(.35f * size); r <= Math.round(.44f * size); r++) {
            for (int x = (left + right)/2 - 2; x <= (left + right)/2 + 2; x++)
                for (int y = (top + bottom)/2 - 2; y <= (top + bottom)/2 + 2; y++) {
                    if (x-r < left || x+r >= right || y-r < top || y+r >= bottom) continue;
                    for (int phase = -1; phase <= 1; phase++) {
                        int agree = 0;
                        for (int j = 0; j < RosetteRays.COUNT; j += 6) {
                            int k = Math.floorMod(j + phase, RosetteRays.COUNT);
                            int px = x + Math.round(r * (right-left)/(float) size * RosetteRays.X[k]);
                            int py = y + Math.round(r * (bottom-top)/(float) size * RosetteRays.Y[k]);
                            if (px < left || px >= right || py < top || py >= bottom) continue;
                            int pos = py * width + px;
                            if (j % 12 == 0 ? (a[pos] & 255) < 158 && (b[pos] & 255) < 158
                                    : (a[pos] & 255) > 175 && (b[pos] & 255) > 175) agree++;
                        }
                        if (agree >= 14) return true;
                    }
                }
        }
        return false;
    }
}
