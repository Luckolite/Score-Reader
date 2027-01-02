// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerHeadRecovery.pairedOpeningLedgerContrast;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class AccidentalPitchEvidence {
    private AccidentalPitchEvidence() {}

    /** Staff rules can split a flat's stem while its bowl merges with the flat one step above. */
    private static void recoverStaggeredFlatThirds(
            List<DetectedNote> notes, List<Component> signs, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Map<Component, Component> owned) {
        for (int i = 1; i < notes.size(); i++) {
            var a = notes.get(i - 1);
            var b = notes.get(i);
            if (!StackedAccidentalEvidence.sharesAccidentalAttack(a, b)
                    || i > 1 && StackedAccidentalEvidence.sharesAccidentalAttack(a, notes.get(i - 2))
                    || i + 1 < notes.size() && StackedAccidentalEvidence.sharesAccidentalAttack(a, notes.get(i + 1))) continue;
            var upper = a.head().centerY() < b.head().centerY() ? a : b;
            var lower = upper == a ? b : a;
            float gap = lower.staffGap(), x = upper.head().centerX(), y = upper.head().centerY();
            float dy = lower.head().centerY() - y;
            if (gap < 14 || gap > 26 || dy < gap * .91f || dy > gap * 1.12f
                    || upper.event().staffStep() - lower.event().staffStep() != 2
                    || !unsignedFlatMember(upper.event()) || !unsignedFlatMember(lower.event())
                    || x < 3.2f * gap || y < 2.2f * gap || lower.head().centerY() + gap >= height) continue;
            Component owner = null;
            for (var sign : signs) {
                float lead = x - sign.maxX();
                if (lead < gap * .66f || lead > gap * 1.21f || y - sign.minY() < gap * 1.55f
                        || y - sign.minY() > gap * 2.18f || sign.maxY() - y < gap * .68f
                        || sign.maxY() - y > gap * 1.45f || sign.minX() < x - gap * 2.75f
                        || sign.maxX() - sign.minX() < gap * .86f) continue;
                int upperX = staggeredFlatSpine(labels, prepared, source, width, y, gap,
                        sign.maxX() - Math.round(gap * .96f), sign.maxX() - Math.round(gap * .65f));
                if (upperX < 0 || staggeredFlatSpine(labels, prepared, source, width, lower.head().centerY(),
                        gap, upperX - Math.round(gap * 1.10f), upperX - Math.round(gap * .74f)) < 0) continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = sign;
            }
            if (owner == null) continue;
            for (int k = i - 1; k <= i; k++) {
                var n = notes.get(k);
                notes.set(k, new DetectedNote(n.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT),
                        n.head(), n.staffGap()));
                owned.put(n.head(), owner);
            }
        }
    }

    private static boolean unsignedFlatMember(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.staffCount() == 2 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int staggeredFlatSpine(byte[] labels, byte[] gray, byte[] raw, int width,
            float y, float gap, int first, int last) {
        if (first < 0 || last + gap >= width) return -1;
        for (int x = first; x <= last; x++)
            if (staggeredFlatInk(labels, gray, width, x, y, gap)
                    && staggeredFlatInk(labels, raw, width, x, y, gap)) return x;
        return -1;
    }

    private static boolean staggeredFlatInk(byte[] labels, byte[] ink, int width, int x, float y, float gap) {
        int shaft = 0, owned = 0;
        for (int row = Math.round(y - gap * 1.54f); row <= Math.round(y - gap * .69f); row++) {
            int at = row * width + x;
            if ((ink[at] & 255) < 165 && (ink[at + 1] & 255) < 165
                    && (ink[at + Math.round(.42f * gap)] & 255) >= 165) {
                shaft++;
                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) owned++;
            }
        }
        if (shaft < gap * .57f || owned < 3) return false;
        // Require an open counter at pitch height and a rim returning to the spine below.
        int rim = 0, rows = 0;
        for (int row = Math.round(y - gap * .36f); row <= Math.round(y + gap * .08f); row++) {
            int at = row * width + x, hole = Math.round(gap * .32f);
            if ((ink[at] & 255) >= 165 || (ink[at + hole] & 255) < 165
                    || (ink[at + hole + 1] & 255) < 165) continue;
            for (int k = Math.round(gap * .90f); k >= Math.round(gap * .57f); k--) {
                if ((ink[at + k] & 255) < 165 && labels[at + k] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    rim += k;
                    rows++;
                    break;
                }
            }
        }
        if (rows < 3) return false;
        int tip = Math.round(rim / (float) rows - gap * .17f);
        for (int row = Math.round(y + gap * .19f); row <= Math.round(y + gap * .45f); row++) {
            int at = row * width + x;
            if ((ink[at] & 255) >= 165 || (ink[at + tip] & 255) < 165
                    || (ink[at + tip + 1] & 255) < 165) continue;
            int end = Math.round(gap * .35f);
            while (end < tip && (ink[at + end] & 255) >= 165) end++;
            if (end < tip) return true;
        }
        return false;
    }

    /** Recover a flat whose pale upper shaft was split from its labelled bowl by a staff rule. */
    static Map<Component, Component> recoverInlineSplitFlatBowls(
            List<DetectedNote> notes, List<Component> signs, Map<?, WrittenAccidentalChoice> existing,
            byte[] labels, byte[] prepared, byte[] source, int width, int height) {
        var owned = new IdentityHashMap<Component, Component>();
        if (prepared == null || source == null || prepared == source || labels.length != prepared.length
                || source.length != prepared.length || prepared.length != (long) width * height)
            return owned;
        for (int i = 1; i < notes.size(); i++) {
            var note = notes.get(i);
            var previous = notes.get(i - 1);
            var event = note.event();
            var prior = previous.event();
            float gap = note.staffGap();
            var choice = existing.get(note.head());
            if (choice != null && (choice.ambiguous()
                    || choice.accidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
            if (gap < 12 || gap > 27 || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.visualSize() != ScoreNoteEvent.VisualSize.FULL || event.staffCount() != 2
                    || event.measureIndex() != prior.measureIndex() || event.staffIndex() != prior.staffIndex()
                    || event.staffStep() != prior.staffStep() || prior.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || event.beamCount() != 2 || prior.beamCount() != 2
                    || (event.articulations() & NoteOrnament.GRACE) != 0
                    || Math.abs(previous.head().centerY() - note.head().centerY()) > gap * .21f
                    || note.head().centerX() - previous.head().centerX() > gap * 2.7f) continue;
            Component match = null;
            for (var sign : signs) {
                float lead = note.head().centerX() - sign.centerX();
                if (lead < gap * .88f || lead > gap * 1.35f
                        || Math.abs(sign.centerY() - note.head().centerY()) > gap * .28f
                        || sign.maxX() - sign.minX() + 1 < gap * .57f
                        || sign.maxX() - sign.minX() + 1 > gap * .82f
                        || sign.maxY() - sign.minY() + 1 < gap * 1.05f
                        || sign.maxY() - sign.minY() + 1 > gap * 1.45f
                        || sign.area() < gap * gap * .28f) continue;
                int left = Math.round(sign.centerX() - gap * .50f);
                int right = Math.round(sign.centerX() + gap * .52f);
                int top = Math.round(note.head().centerY() - gap * 1.80f);
                int bottom = Math.round(note.head().centerY() + gap * .94f);
                if (left <= previous.head().maxX() || right >= note.head().minX() || top < 0 || bottom >= height)
                    continue;
                int rest = 0, upperSpine = 0;
                for (int y = top; y <= bottom; y++) {
                    for (int x = left; x <= right; x++) {
                        byte label = labels[y * width + x];
                        if (label == OmrMeasurePostProcessor.STEM_OR_REST) rest++;
                        if (label == OmrMeasurePostProcessor.CLEF_OR_KEY && y < sign.minY() - gap * .2f
                                && Math.abs(x - sign.minX()) <= gap * .18f) upperSpine++;
                    }
                }
                if (rest > gap * gap * .04f || upperSpine < gap * .34f
                        || !PrintedFlatGlyph.matchesPaleInlineFlat(prepared, width, height, left, top, right, bottom, gap)
                        || !PrintedFlatGlyph.matchesPaleInlineFlat(source, width, height, left, top, right, bottom, gap))
                    continue;
                if (match != null) {
                    match = null;
                    break;
                }
                match = sign;
            }
            if (match == null) continue;
            owned.put(note.head(), match);
            notes.set(i, new DetectedNote(event.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT),
                    note.head(), gap));
        }
        recoverStaggeredFlatThirds(notes, signs, labels, prepared, source, width, height, owned);
        return owned;
    }

    static boolean inlineSplitFlatOwnsEighthRest(ScoreRestEvent rest,
            List<MeasureRegion> measures, List<DetectedNote> notes, Map<Component, Component> owned,
            int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5 || rest.staffCount() != 2
                || rest.measureIndex() < 0 || rest.measureIndex() >= measures.size()) return false;
        var bar = measures.get(rest.measureIndex());
        float x = (bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure()) * width;
        float y = rest.pageY() * height, extent = rest.pageHeight() * height;
        for (var note : notes) {
            var glyph = owned.get(note.head());
            var event = note.event();
            float gap = note.staffGap();
            if (glyph != null && event.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && event.measureIndex() == rest.measureIndex() && event.staffIndex() == rest.staffIndex()
                    && extent >= gap * 1.30f && extent <= gap * 1.95f
                    && Math.abs(x - glyph.centerX()) <= gap * .18f
                    && Math.abs(y - glyph.centerY()) <= gap * .25f) return true;
        }
        return false;
    }

    /** A stemless half on the second space from the top can be a common-time bowl.
     * Both staves must independently read the same sign, and neither may have a stem. */
    static void rejectPairedMeterBowls(List<DetectedNote> notes, List<MeasureRegion> measures,
            byte[] gray, byte[] raw, int width, int height) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || notes.size() < 2) return;
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.event().staffIndex() != 0 || !possibleMeterBowl(a, measures, width)) continue;
            for (int k = 0; k < notes.size(); k++) {
                var b = notes.get(k);
                if (b.event().measureIndex() != a.event().measureIndex() || b.event().staffIndex() != 1
                        || Math.abs(b.head().centerX() - a.head().centerX()) > .28f * a.staffGap()
                        || !possibleMeterBowl(b, measures, width)) continue;
                if (StemAttachmentEvidence.attachedRawStem(gray, width, height, a.head(), a.staffGap()) != null
                        || StemAttachmentEvidence.attachedRawStem(gray, width, height, b.head(), b.staffGap()) != null
                        || !commonTimeBowl(gray, raw, width, height, a.head().centerX(), a.head().centerY(), a.staffGap())
                        || !commonTimeBowl(gray, raw, width, height, b.head().centerX(), b.head().centerY(), b.staffGap()))
                    continue;
                notes.remove(Math.max(i, k));
                notes.remove(Math.min(i, k));
                i--;
                break;
            }
        }
    }

    private static boolean possibleMeterBowl(DetectedNote n, List<MeasureRegion> bars, int width) {
        var event = n.event();
        if (event.staffCount() != 2 || event.staffStep() != 5 || event.measureIndex() < 0
                || event.measureIndex() >= bars.size() || event.beamCount() != 0 || event.augmentationDots() != 0
                || event.unbeamedDurationBeats() != 2 || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || event.kind() != ScoreNoteEvent.Kind.PITCHED || event.visualSize() != ScoreNoteEvent.VisualSize.FULL)
            return false;
        float dx = n.head().centerX() - width * bars.get(event.measureIndex()).left();
        return dx >= 0 && dx <= 2.45f * n.staffGap();
    }

    static boolean commonTimeBowl(byte[] gray, byte[] raw, int width, int height, float x, float y, float g) {
        if (g < 12 || g > 26 || x < 1.5f * g || x + 1.5f * g >= width || y < 2 * g || y + 3 * g >= height)
            return false;
        int top = Math.round(y - 1.5f * g);
        for (int left = Math.round(x - g); left <= x - .69f * g; left++)
            for (int right = Math.round(x + .62f * g); right <= x + .88f * g; right++)
                for (int dy = -2; dy <= 2; dy++)
                    if (CommonTimeMeter.read(gray, width, height, left, right, top + dy, g, 0) == 4
                            && CommonTimeMeter.read(raw, width, height, left, right, top + dy, g, 0) == 4)
                        return true;
        return false;
    }

    static boolean raisedLedgerThird(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff staff, List<Component> heads) {
        if (!RasterEvidence.sameRaster(gray, raw) || raw == gray || physical.index != staff.index || staff.index != 0 || staff.count != 2)
            return false;
        float g = physical.gap, depth = (physical.top - head.centerY()) / g;
        if (g < 12 || g > 25 || depth < 4.08f || depth > 4.95f
                || head.area() < .60f * g * g || head.area() > 1.55f * g * g) return false;
        for (var peer : heads) {
            float dy = peer.centerY() - head.centerY();
            if (Math.abs(peer.centerX() - head.centerX()) > .16f * g || dy < .84f * g || dy > 1.15f * g
                    || Math.abs(head.maxX() - peer.maxX()) > .2f * g
                    || peer.area() < .6f * g * g || peer.area() > 1.55f * g * g) continue;
            return ruledUpperThird(gray, raw, width, height, head.centerX(), head.centerY(), dy);
        }
        return false;
    }

    static boolean ruledUpperThird(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float gap) {
        if (gap < 10 || gap > 27 || x < 1.25f * gap || x + 1.25f * gap >= width
                || y < gap || y + 4.5f * gap >= height) return false;
        var head = new Component(0, Math.round(x - .65f * gap), Math.round(x + .65f * gap), 0, 0, x, y);
        if (!pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, y + .5f * gap, true)
                || !pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, y + 1.5f * gap, true)
                || !pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, y + 2.5f * gap, false)
                || !pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, y + 3.5f * gap, false))
            return false;
        for (int col = Math.round(x + .45f * gap); col <= x + .78f * gap; col++) {
            int stem = 0;
            for (int row = Math.round(y - gap); row < y + .9f * gap; row++) {
                int at = row * width + col;
                if ((gray[at] & 255) < 145 && (raw[at] & 255) < 155) stem++;
            }
            if (stem > 1.68f * gap) return true;
        }
        return false;
    }
}
