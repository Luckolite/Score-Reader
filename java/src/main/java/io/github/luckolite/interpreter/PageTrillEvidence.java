// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Page-local agreement supplements, but never replaces, the generic glyph evidence. */
final class PageTrillEvidence {
    private record Sample(PortableNoteOrnaments.Bounds bounds, PortableOrnamentGlyphs glyph, byte[] crop) {}

    private final List<Sample> samples = new ArrayList<>();
    private final Set<PortableNoteOrnaments.Bounds> confirmed = new HashSet<>();

    PageTrillEvidence(
            PortableOrnamentGlyphs recognizer,
            byte[] gray,
            int width,
            int height,
            List<PortableNoteOrnaments.Bounds> boxes,
            List<PlayingTechniqueDetector.Word> words) {
        byte[] trillMatches = null;
        for (var word : words) {
            if (!word.text().equals("tr")
                    || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) continue;
            float left = word.left() * width,
                    right = word.right() * width,
                    top = word.top() * height,
                    bottom = word.bottom() * height;
            float wordArea = (right - left) * (bottom - top);
            PortableNoteOrnaments.Bounds best = null;
            float area = 0;
            int index = -1;
            for (var box : boxes) {
                index++;
                float size = box.width() * box.height();
                if (size <= area || wordArea > size * 3.5f) continue;
                float overlap =
                        Math.max(0, Math.min(right, box.right) - Math.max(left, box.left))
                                * Math.max(
                                        0, Math.min(bottom, box.bottom) - Math.max(top, box.top));
                if (overlap < size * .9f) continue;
                // 0 means untested, 1 a confirmed template family, and -1 a rejection.
                if (trillMatches == null) trillMatches = new byte[boxes.size()];
                if (trillMatches[index] == 0) {
                    var weak = recognizer.match(gray, width, box);
                    trillMatches[index] = weak.kind() == NoteOrnament.TRILL && !(weak.score() < .30f)
                            ? (byte) 1 : (byte) -1;
                }
                if (trillMatches[index] < 0) continue;
                area = size;
                best = box;
            }
            if (best == null || !confirmed.add(best) || samples.size() >= 32) continue;
            byte[] crop = new byte[best.width() * best.height()];
            for (int y = 0; y < best.height(); y++)
                System.arraycopy(
                        gray,
                        (best.top + y) * width + best.left,
                        crop,
                        y * best.width(),
                        best.width());
            var glyph = new PortableOrnamentGlyphs();
            glyph.add(crop, best.width(), best.height(), NoteOrnament.TRILL, false);
            samples.add(new Sample(best, glyph, crop));
        }
    }

    boolean confirmed(PortableNoteOrnaments.Bounds box) {
        return confirmed.contains(box);
    }

    boolean canRecognize() {
        return samples.size() >= 2;
    }

    boolean recognizes(
            byte[] gray,
            int width,
            PortableNoteOrnaments.Bounds box,
            PortableOrnamentGlyphs.Match weak) {
        return recognizes(gray, width, box, weak, null);
    }

    boolean recognizes(
            byte[] gray,
            int width,
            PortableNoteOrnaments.Bounds box,
            PortableOrnamentGlyphs.Match weak,
            PortableOrnamentGlyphs.Query query) {
        if (weak.kind() != NoteOrnament.TRILL || weak.score() < .30f || !canRecognize())
            return false;
        int agreements = 0;
        for (int i = 0; i < samples.size() && agreements + (samples.size() - i) >= 2; i++) {
            var sample = samples.get(i);
            // The same OCR hit seen in two crop passes is not independent evidence.
            if (sample.bounds.equals(box)) continue;
            if (query == null) query = new PortableOrnamentGlyphs.Query();
            if ((sample.glyph.match(gray, width, box, query).score() >= .82f
                    || alignedInk(sample, gray, width, box)) && ++agreements >= 2)
                return true;
        }
        return false;
    }

    // A faint left-hand flourish on the t can fall outside the component.
    // Compare same-scale ink at the r edge before stretching unequal crops.
    private static boolean alignedInk(Sample sample, byte[] gray, int width,
            PortableNoteOrnaments.Bounds box) {
        int w = sample.bounds.width(), h = sample.bounds.height();
        if (w < 10 || h < 12 || w > 64 || h > 64 || box.width() < w || box.width() > w * 1.30f
                || Math.abs(box.height() - h) > 2 || box.width() == w && box.height() == h)
            return false;
        int n = w * h;
        for (int y = box.bottom - h - 1; y <= box.bottom - h + 1; y++)
            for (int x = box.right - w - 1; x <= box.right - w + 1; x++) {
                if (x < 0 || x + w > width || y < 0 || y + h > gray.length / width) continue;
                long a = 0, b = 0, aa = 0, bb = 0, ab = 0;
                for (int row = 0; row < h; row++) {
                    int origin = (y + row) * width + x;
                    for (int col = 0; col < w; col++) {
                        int p = gray[origin + col] & 255, q = sample.crop[row * w + col] & 255;
                        a += p;
                        b += q;
                        aa += p * p;
                        bb += q * q;
                        ab += p * q;
                    }
                }
                long varianceA = aa * n - a * a, varianceB = bb * n - b * b;
                if (Math.min(varianceA, varianceB) > 900L * n * n
                        && ab * n - a * b >= .90 * Math.sqrt((double) varianceA * varianceB)) return true;
            }
        return false;
    }
}
