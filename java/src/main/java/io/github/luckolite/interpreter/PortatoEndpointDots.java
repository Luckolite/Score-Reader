// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Retains compact printed staccato dots at the already-owned ends of short slurs. */
final class PortatoEndpointDots {
    private PortatoEndpointDots() {}

    record Dot(int x, int y, float score) {}
    private record Tip(float x, float y, int direction, float gap) {}
    private record Ring(int radius, int inner, int disk, int halo, byte[] weights) {}

    static ScorePageInterpretation retain(ScorePageInterpretation score, byte[] raw, byte[] normalized,
            int width, int height, int page) {
        var notes = score.notes();
        var phrase = score.slurSource();
        if (raw == null || normalized == null || raw == normalized || raw.length != (long) width * height
                || normalized.length != raw.length || notes.size() > 4096 || phrase.spans().size() > 1024
                || !phrase.hasOriginalOwners()) return score;
        var owners = new HashMap<ScoreSlurPages.Anchor, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var origin = phrase.noteOrigins().get(i);
            if (origin.isPresent() && origin.get().pageIndex() == page) owners.put(origin.get(), i);
        }
        var tipsByOwner = new HashMap<Integer, List<Tip>>();
        for (var span : phrase.spans()) {
            if (span.start().pageIndex() != page || span.end().pageIndex() != page
                    || span.lineType() != ScoreSlurSpan.LineType.SOLID) continue;
            Integer start = owners.get(span.start()), end = owners.get(span.end());
            if (start == null || end == null) continue;
            int measure = notes.get(start).measureIndex();
            if (measure != notes.get(end).measureIndex() || measure < 0 || measure >= score.measures().size()) continue;
            var box = score.measures().get(measure);
            float gap = (box.bottom() - box.top()) * height / 8.2f;
            if (gap < 12 || gap > 24) continue;
            int direction;
            if (span.placement() == ScoreSlurSpan.Placement.ABOVE) direction = 1;
            else if (span.placement() == ScoreSlurSpan.Placement.BELOW) direction = -1;
            else continue;
            var arcs = span.evidence();
            if (arcs.size() != 1 || arcs.get(0).pageIndex() != page) continue;
            var arc = arcs.get(0);
            float a = arc.startX() * width, b = arc.endX() * width;
            if (b - a < gap * 1.25f) continue;
            tipsByOwner.computeIfAbsent(start, unused -> new ArrayList<>())
                    .add(new Tip(a, arc.startY() * height, direction, gap));
            tipsByOwner.computeIfAbsent(end, unused -> new ArrayList<>())
                    .add(new Tip(b, arc.endY() * height, direction, gap));
        }
        ArrayList<ScoreNoteEvent> edited = null;
        var masks = new HashMap<Float, Ring>();
        for (var entry : tipsByOwner.entrySet()) {
            int owner = entry.getKey();
            var note = notes.get(owner);
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.staffCount() != 1 || note.crossStaffBeam()
                    || (note.articulations() & (NoteArticulation.STACCATO | NoteArticulation.STACCATISSIMO
                            | NoteOrnament.GRACE)) != 0) continue;
            var region = score.measures().get(note.measureIndex());
            float x = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
            float y = note.pageY() * height;
            for (var t : entry.getValue()) {
                float gap = t.gap();
                if (Math.abs(x - t.x()) > .82f * gap || (y - t.y()) * t.direction() < .52f * gap) continue;
                var ring = masks.computeIfAbsent(gap, PortatoEndpointDots::ring);
                var a = best(raw, width, height, x, y, t, ring);
                if (a == null) continue;
                var b = best(normalized, width, height, x, y, t, ring);
                if (b == null || Math.abs(a.x() - b.x()) > 1 || Math.abs(a.y() - b.y()) > 1) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                edited.set(owner, note.withArticulations(note.articulations() | NoteArticulation.STACCATO));
                break;
            }
        }
        if (edited == null) return score;
        return score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static Ring ring(float gap) {
        int r = (int) Math.ceil(.34f * gap), size = 2 * r + 1;
        byte[] mask = new byte[size * size];
        int inner = 0, disk = 0, halo = 0;
        for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++) {
            double distance = Math.hypot(x,y) / gap;
            int index = (y + r) * size + x + r;
            if (distance <= .163) {
                mask[index] = 1;
                inner++;
                disk++;
            } else if (distance <= .239) {
                mask[index] = 2;
                disk++;
            } else if (distance > .265 && distance <= .34) {
                mask[index] = 3;
                halo++;
            }
        }
        return new Ring(r, inner, disk, halo, mask);
    }

    private static Dot best(byte[] ink, int width, int height, float x, float y, Tip tip, Ring ring) {
        float gap = tip.gap();
        int r = ring.radius(), step = 2 * r + 1;
        int left = Math.max(r, Math.round(Math.max(x - .56f * gap, tip.x() - .76f * gap)));
        int right = Math.min(width - r - 1, Math.round(Math.min(x + .68f * gap, tip.x() + .76f * gap)));
        int top = Math.max(r, Math.round(tip.y() - .95f * gap));
        int bottom = Math.min(height - r - 1, Math.round(tip.y() + .95f * gap));
        Dot best = null;
        for (int cy = top; cy <= bottom; cy++) {
            if ((y - cy) * tip.direction() < .55f * gap || (cy - tip.y()) * tip.direction() < -.42f * gap)
                continue;
            for (int cx = left; cx <= right; cx++) {
                int inner = 0, disk = 0, halo = 0, p = 0;
                for (int row = cy - r; row <= cy + r; row++) {
                    int offset = row * width + cx - r;
                    for (int col = 0; col < step; col++, p++) {
                        if ((ink[offset + col] & 255) >= 145) continue;
                        switch (ring.weights()[p]) {
                            case 1 -> { inner++; disk++; }
                            case 2 -> disk++;
                            case 3 -> halo++;
                            default -> {}
                        }
                    }
                }
                if (inner < .80f * ring.inner() || disk < .59f * ring.disk()) continue;
                float score = disk / (float) ring.disk() - .52f * halo / ring.halo();
                if (score >= .64f && (best == null || score >= best.score())) best = new Dot(cx, cy, score);
            }
        }
        // A printed dot can touch the slur or a staff rule above its own
        // head. Beyond the central band, require a separate ink island
        // rather than accepting the bend of a passing stroke.
        if (best != null && Math.abs(best.x() - x) > .4f * gap
                && !detached(ink, width, height, best.x(), best.y(), gap)) return null;
        return best;
    }

    // A slur tip or a stem crossing a staff rule can fill the central disk
    // and leave most of its halo clear. Follow the actual connected ink
    // beyond the halo before assigning an extra articulation.
    static boolean detached(byte[] ink, int width, int height, int x, int y, float gap) {
        int radius = Math.round(.46f * gap);
        if (radius < 2 || radius > 12 || x < radius || y < radius
                || x >= width - radius || y >= height - radius || (ink[y * width + x] & 255) >= 145)
            return false;
        int side = radius * 2 + 1;
        int[] queue = new int[side * side];
        boolean[] seen = new boolean[queue.length];
        queue[0] = radius * side + radius;
        seen[queue[0]] = true;
        int count = 1;
        for (int i = 0; i < count; i++) {
            int dx = queue[i] % side - radius, dy = queue[i] / side - radius;
            if (Math.abs(dx) == radius || Math.abs(dy) == radius) return false;
            for (int row = -1; row <= 1; row++) {
                int at = (y + dy + row) * width + x + dx;
                for (int col = -1; col <= 1; col++) {
                    int next = queue[i] + row * side + col;
                    if (seen[next] || (ink[at + col] & 255) >= 145) continue;
                    seen[next] = true;
                    queue[count++] = next;
                }
            }
        }
        return true;
    }
}
