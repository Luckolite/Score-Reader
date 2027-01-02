// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class DetachedDotEvidence {
    private DetachedDotEvidence() {}

    static boolean followingFingeringTwoOwnsDot(
            byte[] gray, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 10 || gap > 26 || advance < gap * 1.33f || advance > gap * 1.61f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component following = null;
        for (var next : nearby) {
            float descent = next.centerY() - head.centerY();
            float fromDot = next.centerX() - dot.centerX();
            if (descent < gap * 1.20f || descent > gap * 1.58f
                    || fromDot < gap * .30f || fromDot > gap * .47f
                    || next.minY() - dot.maxY() < gap * .85f
                    || next.maxX() - next.minX() + 1 < gap) continue;
            if (following != null) return false;
            following = next;
        }
        if (following == null) return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(gray, width, height, following, gap);
        if (a == null || b == null || a[2] != 1 || b[2] != 1
                || !twoSharedBeamRails(gray, width, height, a, b, gap, 1.72f)) return false;
        int l = Math.round(following.centerX() - gap * .84f);
        int r = Math.round(following.centerX() + gap * .73f);
        int t = Math.round(following.centerY() - gap * 2.27f);
        int bottom = Math.round(following.minY() - gap * .12f);
        if (l < 0 || t < 0 || r >= width || bottom >= height || t >= bottom) return false;
        var captured = RawNumeralComponents.capture(
                gray, width, height, l, t, r, bottom, 180, () -> {}, () -> {});
        RawNumeralComponents.Component digit = null;
        for (var glyph : captured.components()) {
            float w = glyph.right - glyph.left + 1;
            float h = glyph.bottom - glyph.top + 1;
            if (glyph.left <= l || glyph.right >= r || glyph.top <= t || glyph.bottom >= bottom
                    || w < gap * .63f || w > gap * .96f || h < gap * .89f || h > gap * 1.25f
                    || following.minY() - glyph.bottom < gap * .29f
                    || Math.abs((glyph.left + glyph.right) * .5f - following.centerX()) > gap * .29f
                    || dot.minX() < glyph.left || dot.maxX() > glyph.right || dot.minY() < glyph.top
                    || dot.maxY() > glyph.bottom || dot.centerX() > glyph.left + w * .40f
                    || dot.centerY() > glyph.top + h * .48f) continue;
            if (digit != null) return false;
            digit = glyph;
        }
        if (digit == null) return false;
        int constituentInk = 0;
        for (int i = 0; i < digit.size(); i++) {
            int pixel = digit.pixel(i);
            int x = pixel % width, y = pixel / width;
            if (x >= dot.minX() && x <= dot.maxX() && y >= dot.minY() && y <= dot.maxY()
                    && (gray[pixel] & 255) <= 165) constituentInk++;
        }
        if (constituentInk < dot.area() * .90f) return false;
        var reading = JoinedDigitTemplates.inspect(gray, width, height, new java.util.BitSet(),
                digit.left, digit.top, digit.right, digit.bottom, () -> {});
        return reading != null && reading.digit() == 2;
    }

    /** A detached dot centered on the following head can mimic a widely spaced second dot. */
    static boolean widelySpacedStaccatoPair(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component first,
            Component second,
            List<Component> nearby,
            float gap) {
        float firstAdvance = first.centerX() - head.centerX();
        // A narrow vertical staccato may contain almost as much ink as the genuine dot.
        boolean narrowStaccato =
                second.area() < first.area()
                        && second.maxY() - second.minY() + 1 >= (second.maxX() - second.minX() + 1) * 1.30f;
        if (gap < 8
                || firstAdvance < gap * .98f
                || firstAdvance > gap * 1.32f
                || second.centerX() - first.centerX() < gap * 1.12f
                || (second.area() > first.area() * .88f && !narrowStaccato)
                || head.maxX() - head.minX() + 1 < gap * .9f) return false;

        Component next = null;
        for (Component candidate : nearby) {
            float advance = candidate.centerX() - head.centerX();
            float step = Math.abs(candidate.centerY() - head.centerY());
            int direction = candidate.centerY() > head.centerY() ? 1 : -1;
            float staccatoOffset = direction * (candidate.centerY() - second.centerY());
            float clearance =
                    direction > 0 ? candidate.minY() - second.maxY() : second.minY() - candidate.maxY();
            if (advance < gap * 2.2f
                    || advance > gap * 2.8f
                    || step < gap * .82f
                    || step > gap * 1.17f
                    || staccatoOffset < gap * 1.12f
                    || staccatoOffset > gap * 1.36f
                    || Math.abs(second.centerX() - candidate.centerX())
                            > gap * (narrowStaccato ? .16f : .13f)
                    || candidate.maxX() - candidate.minX() + 1 < gap * .9f
                    || clearance < gap * .3f) continue;
            if (next != null) return false;
            next = candidate;
        }
        if (next == null) return false;
        int direction = next.centerY() > head.centerY() ? 1 : -1;
        int[] firstStem = attachedRawStem(gray, width, height, head, gap);
        int[] nextStem = attachedRawStem(gray, width, height, next, gap);
        if (firstStem == null
                || nextStem == null
                || firstStem[2] != direction
                || nextStem[2] != direction
                || Math.abs(firstStem[1] - nextStem[1]) > gap * .65f) return false;
        if ((second.area() > first.area() * .88f
                        || Math.abs(second.centerX() - next.centerX()) > gap * .13f)
                && !twoSharedBeamRails(gray, width, height, firstStem, nextStem, gap)) return false;
        return direction < 0
                ? isolatedLowerStaccato(gray, width, height, head, gap)
                : isolatedUpperStaccato(gray, width, height, head, gap, .97f, 1.39f);
    }

    static boolean isolatedUpperStaccato(
            byte[] gray, int width, int height, Component head, float gap, float near, float far) {
        int left = Math.round(head.centerX() - gap * .14f);
        int right = Math.round(head.centerX() + gap * .14f);
        int top = Math.round(head.centerY() - gap * far);
        int bottom = Math.round(head.centerY() - gap * near);
        int core = Math.max(1, Math.round(gap * .095f));
        int ring = Math.max(core + 2, Math.round(gap * .31f));
        if (left < ring || top < ring || right + ring >= width || bottom + ring >= height)
            return false;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                if (grayInk(gray, width, x - core, x + core, y - core, y + core, 105)
                        < (2 * core + 1) * (2 * core + 1) * .72f) continue;
                if (grayInk(gray, width, x - ring, x + ring, y - ring, y - ring, 155) == 0
                        && grayInk(gray, width, x - ring, x + ring, y + ring, y + ring, 155) == 0
                        && grayInk(gray, width, x - ring, x - ring, y - ring, y + ring, 155) == 0
                        && grayInk(gray, width, x + ring, x + ring, y - ring, y + ring, 155) == 0)
                    return true;
            }
        }
        return false;
    }

    /** A freestanding mark above two closed rails can extend only the permissive shaft trace. */
    static boolean interiorPairProfile(byte[] gray, int width, int height, int x, int y, float gap) {
        int near=Math.round(.43f*gap), far=Math.round(1.04f*gap);
        int top=Math.round(-.8f*gap), bottom=Math.round(2.25f*gap);
        if (x < far || x+far >= width || y+top < 0 || y+bottom >= height) return false;
        int span=far-near+1;
        for (int side=-1; side<=1; side+=2) {
            boolean separated=false;
            for (int dy=top; dy<=bottom; dy++) {
                int sum=0;
                int pos=(y+dy)*width+x;
                for (int dx=near; dx<=far; dx++) sum+=gray[pos+side*dx]&255;
                if (dy < -.08f*gap || dy > 1.86f*gap) {
                    if (sum < span*90) return false;
                } else if ((dy >= .22f*gap && dy <= .52f*gap)
                        || (dy >= 1.12f*gap && dy <= 1.45f*gap)) {
                    if (sum > span*80) return false;
                } else if (dy >= .64f*gap && dy <= .95f*gap && sum > span*110) {
                    separated=true;
                }
            }
            if (!separated) return false;
        }
        return true;
    }

    static boolean detachedMarkAboveDoubleBeam(
            byte[] gray, int width, int height, Component head, List<Component> heads, float gap) {
        if (gray == null || gap < 10 || gap > 24 || head.maxX() - head.minX() + 1 < gap) return false;
        int[] bridged = attachedRawStem(gray, width, height, head, gap);
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 0);
        if (stem == null
                || bridged == null
                || stem[2] != -1
                || bridged[2] != -1
                || Math.abs(stem[0] - bridged[0]) > gap * .19f
                || stem[1] - bridged[1] < gap * .55f
                || stem[1] - bridged[1] > gap * 1.45f
                || head.centerY() - stem[1] < gap * 3) return false;
        if (stem[1] - bridged[1] < gap * .85f) {
            // An annotation can extend the traced shaft between two beamed chords.
            // Check both flanks for a separated pair without a hook on either side.
            if (!interiorPairProfile(gray, width, height, stem[0], stem[1], gap)) return false;
            boolean leftPeer = false, rightPeer = false;
            for (var peer : heads) {
                float dx = peer.centerX()-head.centerX();
                if (Math.abs(dx) < 1.55f*gap || Math.abs(dx) > 2.65f*gap
                        || Math.abs(peer.centerY()-head.centerY()) > .45f*gap
                        || peer.maxX()-peer.minX()+1 < gap*.92f) continue;
                var other = StemAttachmentEvidence.attachedRawStem(gray,width,height,peer,gap,0);
                if (other == null || other[2] != -1 || Math.abs(other[1]-stem[1]) > gap*.2f) continue;
                if (dx < 0) leftPeer=true;
                else rightPeer=true;
                if (leftPeer && rightPeer) return true;
            }
            return false;
        }
        int left = Math.round(head.centerX() - gap * 1.17f);
        int right = Math.round(head.centerX() + gap * 1.17f);
        int top = Math.round(bridged[1] - gap * .57f);
        int bottom = stem[1] - 1;
        if (left < 0 || right >= width || top < 0 || bottom >= height || top >= bottom)
            return false;
        var field =
                RawNumeralComponents.capture(
                        gray, width, height, left, top, right, bottom, () -> {}, () -> {});
        RawNumeralComponents.Component detached = null;
        for (var part : field.components()) {
            if (part.size() < gap * gap * .12f) continue;
            if (detached != null
                    || part.left <= left
                    || part.right >= right
                    || part.top <= top
                    || part.bottom >= bottom
                    || part.left > bridged[0] - 2
                    || part.right < bridged[0]
                    || part.right - part.left + 1 < gap * .62f
                    || part.right - part.left + 1 > gap * 1.15f
                    || part.bottom - part.top + 1 < gap * .87f
                    || part.bottom - part.top + 1 > gap * 1.35f) return false;
            detached = part;
        }
        if (detached == null) return false;

        Component prior = null;
        for (var candidate : heads) {
            float distance = head.centerX() - candidate.centerX();
            if (distance < gap * 1.8f
                    || distance > gap * 2.56f
                    || Math.abs(head.centerY() - candidate.centerY()) > gap * 1.2f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (prior != null) return false;
            prior = candidate;
        }
        if (prior == null) return false;
        int[] previous = StemAttachmentEvidence.attachedRawStem(gray, width, height, prior, gap, 0);
        return previous != null
                && previous[2] == -1
                && twoSharedBeamRails(gray, width, height, previous, stem, gap, 1.86f, 1)
                && whiteBeyondUpStemBeamEnd(gray, width, height, stem, gap)
                && !OwnedTertiaryBeamlets.ownsThirdRailAtUpStemEnd(
                        gray, width, height, stem, previous, gap);
    }

    private static boolean whiteBeyondUpStemBeamEnd(
            byte[] gray, int width, int height, int[] stem, float gap) {
        int left = stem[0] + Math.round(gap * .28f);
        int right = stem[0] + Math.round(gap * .83f);
        int top = stem[1] + Math.round(gap * .2f);
        int bottom = stem[1] + Math.round(gap * 1.28f);
        return right < width
                && bottom < height
                && grayInk(gray, width, left, right, top, bottom, 140) <= gap * .18f;
    }

    static boolean twoSharedBeamRails(
            byte[] gray, int width, int height, int[] a, int[] b, float gap) {
        return twoSharedBeamRails(gray, width, height, a, b, gap, 2);
    }

    static boolean twoSharedBeamRails(
            byte[] gray, int width, int height, int[] a, int[] b, float gap, float minimumSpan) {
        return twoSharedBeamRails(gray, width, height, a, b, gap, minimumSpan, -1);
    }

    static boolean twoSharedBeamRails(
            byte[] gray,
            int width,
            int height,
            int[] a,
            int[] b,
            float gap,
            float minimumSpan,
            int depthDirection) {
        int margin = Math.round(gap * .4f), span = b[0] - a[0];
        if (span < gap * minimumSpan
                || Math.abs(a[1] - b[1]) > span * .22f
                || Math.min(a[1], b[1]) < gap * 1.2f
                || Math.max(a[1], b[1]) >= height) return false;
        for (float depth : new float[] {.26f, .96f}) {
            boolean rail = true;
            int radius = Math.round(gap * .12f);
            for (int x = a[0] + margin; x <= b[0] - margin; x++) {
                float projectedTip = a[1] + (b[1] - a[1]) * (x - a[0]) / (float) span;
                int center = Math.round(projectedTip + depthDirection * depth * gap);
                if (center - radius < 0 || center + radius >= height) return false;
                if (grayInk(gray, width, x, x, center - radius, center + radius, 120) < 2 * radius)
                    rail = false;
            }
            if (!rail) return false;
        }
        return true;
    }

    static boolean isolatedLowerStaccato(
            byte[] gray, int width, int height, Component head, float gap) {
        return isolatedLowerStaccato(gray, width, height, head, gap, .92f, 1.20f);
    }

    static boolean isolatedLowerStaccato(
            byte[] gray, int width, int height, Component head, float gap, float near, float far) {
        return isolatedLowerStaccato(gray, width, height, head, gap, near, far, .78);
    }

    static boolean isolatedLowerStaccato(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float near,
            float far,
            double coreFill) {
        return centerOwnedLowerStaccato(gray, width, height, head.centerX(), head.centerY(), gap, near, far, coreFill);
    }

    static boolean centerOwnedLowerStaccato(
            byte[] gray, int width, int height, float headX, float headY,
            float gap, float near, float far, double coreFill) {
        return centerOwnedLowerStaccato(gray, width, height, headX, headY, gap, near, far, coreFill, .33f);
    }

    static boolean centerOwnedLowerStaccato(
            byte[] gray, int width, int height, float headX, float headY,
            float gap, float near, float far, double coreFill, float radius) {
        int left = Math.round(headX - gap * .14f);
        int right = Math.round(headX + gap * .18f);
        int top = Math.round(headY + gap * near);
        int bottom = Math.round(headY + gap * far);
        int core = Math.max(1, Math.round(gap * .095f));
        int ring = Math.max(core + 2, Math.round(gap * radius));
        if (left < ring || top < ring || right + ring >= width || bottom + ring >= height)
            return false;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                if (grayInk(gray, width, x - core, x + core, y - core, y + core, 105)
                        < Math.ceil((2 * core + 1) * (2 * core + 1) * coreFill)) continue;
                if (grayInk(gray, width, x - ring, x + ring, y - ring, y - ring, 155) != 0
                        || grayInk(gray, width, x - ring, x + ring, y + ring, y + ring, 155) != 0
                        || grayInk(gray, width, x - ring, x - ring, y - ring, y + ring, 155) != 0
                        || grayInk(gray, width, x + ring, x + ring, y - ring, y + ring, 155) != 0)
                    continue;
                return true;
            }
        }
        return false;
    }

    /** A dark crossing on a bounded barline can resemble an augmentation dot. */
    static boolean dotOnPrintedRuleEnd(
            byte[] gray, int width, int height, Component dot, float gap, List<Component> heads) {
        if (gap < 6 || heads == null) return false;
        int cx = Math.round(dot.centerX()), center = Math.round(dot.centerY());
        int radius = Math.max(1, Math.round(gap * .12f));
        int flank = Math.max(3, Math.round(gap * .42f));
        if (cx - radius - flank < 0 || cx + radius + flank >= width) return false;
        for (int index = 0; index < 5; index++) {
            int direction = (index & 1) == 0 ? -1 : 1;
            boolean inner = index >= 2;
            if (index == 2) {
                // An interior crossing needs a shaft above and below its core.
                if (center < gap || center + gap >= height) return false;
                for (int side : new int[]{-1, 1}) {
                    int row = center + side * Math.round(.5f * gap);
                    if (grayInk(gray, width, cx-radius, cx+radius, row, row, 170) == 0) return false;
                }
            }
            int cy = center - direction * Math.round((index / 2) * gap);
            int end = Math.round(cy + direction * gap * 4);
            int low = Math.min(cy, end), high = Math.max(cy, end);
            if (low - gap < 0 || high + gap >= height) continue;
            boolean owned = false;
            for (Component head : heads)
                if (head.maxX() >= cx - gap * .3f
                        && head.minX() <= cx + gap * .3f
                        && head.maxY() >= low - gap * .3f
                        && head.minY() <= high + gap * .3f) owned = true;
            if (owned) continue;
            boolean bounded = true;
            for (int y :
                    new int[] {
                        Math.round(cy - direction * gap * .65f),
                        Math.round(end + direction * gap * .65f)
                    })
                for (int x = cx - radius; x <= cx + radius; x++)
                    if ((gray[y * width + x] & 255) < 205) bounded = false;
            if (!bounded) continue;
            boolean shaft = true;
            for (int space = 0; space < 4; space++) {
                int samples = 0, hits = 0;
                for (int step = Math.round((space + .25f) * gap);
                        step <= Math.round((space + .75f) * gap);
                        step++) {
                    int y = cy + direction * step;
                    samples++;
                    for (int x = cx - radius; x <= cx + radius; x++) {
                        int ink = gray[y * width + x] & 255;
                        if (ink <= 170
                                && (gray[y * width + x - flank] & 255) >= ink + 25
                                && (gray[y * width + x + flank] & 255) >= ink + 25) {
                            hits++;
                            break;
                        }
                    }
                }
                if (samples < 3 || hits < samples * .9f) shaft = false;
            }
            if (!shaft) continue;
            int rules = 0;
            for (int line = 0; line < 5; line++) {
                int samples = 0, hits = 0, row = Math.round(cy + direction * line * gap);
                // Close chords can cover the outer part of a rule. Require
                // stronger contrast on both short arms for interior crossings.
                int from = Math.round(gap * (inner ? .32f : .7f));
                int to = Math.round(gap * (inner ? .8f : 1.8f));
                for (int side : new int[] {-1, 1})
                    for (int step = from; step <= to; step++) {
                        int x = cx + side * step;
                        if (x < 0 || x >= width) continue;
                        samples++;
                        for (int y = row - radius; y <= row + radius; y++) {
                            int ink = gray[y * width + x] & 255;
                            if (ink <= 170
                                    && (gray[(y - flank) * width + x] & 255) >= ink + 25
                                    && (gray[(y + flank) * width + x] & 255) >= ink + 25) {
                                hits++;
                                break;
                            }
                        }
                    }
                if (samples >= gap && hits >= samples * (inner ? .9f : .65f)) rules++;
            }
            if (rules == 5) return true;
        }
        return false;
    }

    /** A tiny threshold island in shaded paper needs an independently contrasting printed core. */
    static boolean augmentationDotContrast(
            byte[] gray, int width, int height, Component dot, float gap) {
        int radius = Math.max(4, Math.round(gap)),
                cx = Math.round(dot.centerX()),
                cy = Math.round(dot.centerY());
        int[] tones = new int[256];
        int count = 0;
        for (int y = Math.max(0, cy - radius); y <= Math.min(height - 1, cy + radius); y++)
            for (int x = Math.max(0, cx - radius); x <= Math.min(width - 1, cx + radius); x++) {
                tones[gray[y * width + x] & 255]++;
                count++;
            }
        int target = (count * 3 + 3) / 4, paper = 0, seen = tones[0];
        while (seen < target && paper < 255) seen += tones[++paper];
        int core = 0;
        for (int y = dot.minY(); y <= dot.maxY(); y++)
            for (int x = dot.minX(); x <= dot.maxX(); x++)
                if ((gray[y * width + x] & 255) <= paper - 30) core++;
        return core >= Math.max(1, Math.round(dot.area() * .20f));
    }

    static boolean staccatoAtNextHead(
            Component dot, Component head, List<Component> neighboringHeads, float gap,
            byte[] gray, int width, int height, boolean hollowHead) {
        for (Component next : neighboringHeads)
            if (next != head
                    && next.maxX() > head.maxX()
                    && next.centerX() - head.centerX() > gap * .8f
                    && next.centerX() - head.centerX() < gap * 2.4f
                    && Math.abs(dot.centerX() - next.centerX()) < gap * .35f) {
                boolean below =
                        Math.abs(next.centerY() - head.centerY()) < gap * .6f
                                && dot.centerY() - next.centerY() > gap * .5f
                                && dot.centerY() - next.centerY() < gap * 1.3f;
                // A descending interval can put the next head's upper staccato
                // beside the previous head. Its own vertical column owns the mark.
                boolean above =
                        Math.abs(next.centerY() - head.centerY()) > gap * .7f
                                && Math.abs(next.centerY() - head.centerY()) < gap * 1.5f
                                && next.maxX() - next.minX() + 1 >= gap * .8f
                                && next.centerY() - dot.centerY() > gap * .8f
                                && next.centerY() - dot.centerY() < gap * 2.5f;
                // A centered dot beside a downstem half can align with the head in an
                // adjacent upstem voice. An upper staccato belongs beyond that upstem.
                if (above && hollowHead && gray != null
                        && Math.abs(dot.centerY() - head.centerY()) <= gap * .24f
                        && PrintedStemDirection.detect(gray, width, height,
                                head.centerX(), head.centerY(), gap) < 0
                        && PrintedStemDirection.detect(gray, width, height,
                                next.centerX(), next.centerY(), gap) > 0) continue;
                if (above && dotBetweenSharedUpstemHeads(
                        gray, width, height, next, dot, neighboringHeads, gap)) continue;
                // A short leap beside a chord puts the next staccato in the
                // duration corridor. Require a second head on the same column
                // and keep marks within the vertical span of a chord.
                if (!hollowHead && Math.abs(next.centerX() - dot.centerX()) < gap * .15f
                        && next.centerX() - head.centerX() > gap * 1.6f
                        && Math.abs(dot.centerY() - head.centerY()) < gap * .75f
                        && Math.abs(next.centerY() - dot.centerY()) > gap * .75f
                        && Math.abs(next.centerY() - dot.centerY()) < gap * 1.65f
                        && (head.centerY() - dot.centerY()) * (dot.centerY() - next.centerY()) > 0
                        && (next.maxX()-next.minX()+1) >= gap * .8f && (dot.maxX()-dot.minX()+1) < gap * .65f) {
                    boolean chord = false, inside = false;
                    for (var other : neighboringHeads) {
                        if (other == head || other == next || (other.maxX()-other.minX()+1) < gap * .8f) continue;
                        boolean aligned = Math.abs(other.centerX() - next.centerX()) < gap * .2f;
                        if (!aligned && Math.abs(other.centerX() - head.centerX()) >= gap * .2f) continue;
                        float span = Math.abs(other.centerY() - (aligned ? next : head).centerY());
                        if (span > gap * 6) continue;
                        if (aligned && (other.centerY() - dot.centerY()) * (next.centerY() - dot.centerY()) < 0)
                            inside = true;
                        if (span > gap * 1.65f) chord = true;
                    }
                    if (chord && !inside) return true;
                }
                // A sloping staff can move a rising second outside the vertical
                // window. Require a separate articulation under the first head.
                if (!hollowHead && gray != null && gap >= 8
                        && head.centerY() - next.centerY() >= .6f * gap
                        && head.centerY() - next.centerY() < .8f * gap
                        && dot.centerY() - next.centerY() > .8f * gap
                        && dot.centerY() - next.centerY() < 1.32f * gap
                        && Math.abs(dot.centerX() - next.centerX()) < .14f * gap
                        && dot.minY() - next.maxY() >= .24f * gap
                        && dot.centerX() - head.centerX() > 1.55f * gap
                        && centerOwnedLowerStaccato(gray, width, height, head.centerX(),
                                head.centerY(), gap, .9f, 1.7f, .6)) {
                    // Leave tilted chords to alignInclinedStaccatos, which
                    // resolves both the mark and the common onset together.
                    for (var upper : neighboringHeads)
                        if (upper.centerY() < head.centerY() - 1.35f * gap && upper.centerY() >= head.centerY() - 4 * gap
                                && Math.abs(upper.centerX() - head.centerX()) <= gap) return false;
                    return true;
                }
                // On a rising fourth the next articulation can sit directly
                // beside this head. Check for its partner below this note.
                if (!hollowHead && gray != null && gap >= 9 && gap <= 25
                        && Math.abs(head.centerY() - next.centerY() - 1.5f*gap) < .18f*gap
                        && Math.abs(dot.centerX() - next.centerX()) < .13f*gap
                        && Math.abs(dot.centerY() - head.centerY()) < .32f*gap
                        && dot.minY() - next.maxY() >= .30f*gap
                        && next.maxX() - next.minX() + 1 >= gap && head.maxX() - head.minX() + 1 >= gap
                        && dot.centerX() - head.centerX() > 1.6f*gap
                        && centerOwnedLowerStaccato(gray, width, height, head.centerX(), head.centerY(),
                                gap, .95f, 1.65f, .55)) return true;
                // A following staccato on a rising third can fall beside the
                // accented middle note. Require the same mark at the start
                // of the figure and a clear gap above the candidate.
                if (!hollowHead && gray != null && gap >= 9 && gap <= 25
                        && dot.centerX()-head.centerX() > 1.8f*gap
                        && Math.abs(dot.centerX()-next.centerX()) < .11f*gap
                        && Math.abs(head.centerY()-next.centerY()-gap) < .16f*gap
                        && dot.minY()-next.maxY() >= .30f*gap
                        && Math.abs(dot.centerY()-next.centerY()-1.2f*gap) < .25f*gap
                        && (next.maxX()-next.minX()+1) >= gap && head.maxX()-head.minX()+1 >= gap
                        && centerOwnedLowerStaccato(gray,width,height,next.centerX(),next.centerY(),
                                gap,1f,1.45f,.55)) {
                    for (var before : neighboringHeads) {
                        float span = (head.centerX()-before.centerX())/gap;
                        if (span > 1.8f && span < 3.5f
                                && Math.abs(before.centerY()-head.centerY()) < .18f*gap
                                && before.maxX()-before.minX()+1 >= gap
                                && centerOwnedLowerStaccato(gray,width,height,before.centerX(),
                                        before.centerY(),gap,.95f,1.65f,.75)) return true;
                    }
                }

                if (below || above) return true;
            }
        return false;
    }

    /** A mark within a following chord's vertical span cannot be its upper staccato. */
    private static boolean dotBetweenSharedUpstemHeads(
            byte[] gray, int width, int height, Component lower, Component dot,
            List<Component> heads, float gap) {
        if (gray == null || gap < 10 || gap > 27
                || dot.maxX() + gap * .06f >= lower.maxX()) return false;
        for (Component upper : heads) {
            float separation = lower.centerY() - upper.centerY();
            if (separation < gap * 1.7f || separation > gap * 3.0f
                    || Math.abs(lower.centerX() - upper.centerX()) > gap * .24f
                    || Math.abs(lower.maxX() - upper.maxX()) > gap * .20f
                    || dot.minY() <= upper.maxY() + gap * .34f
                    || dot.maxY() >= lower.minY() - gap * .22f) continue;
            int top = upper.maxY(), bottom = lower.minY();
            int left = Math.max(dot.maxX() + 2, Math.max(lower.maxX(), upper.maxX()) - 3);
            int right = Math.min(width - 2, Math.min(lower.maxX(), upper.maxX()) + 2);
            if (top < 1 || bottom >= height) continue;
            for (int x = left; x <= right; x++) {
                boolean complete = true;
                for (int y = top; y <= bottom; y++) {
                    if ((gray[y * width + x] & 255) >= 155) {
                        complete = false;
                        break;
                    }
                }
                if (complete) return true;
            }
        }
        return false;
    }

    /**
     * Faint dots may have no substantial pixels at the normal ink cutoff. Require an isolated
     * rounded body with a smaller, centered dark core at a second cutoff; all normal engraving and
     * line-fragment guards still apply.
     */
    static List<Component> fadedAugmentationDots(
            byte[] gray, int width, int height, Component head, float gap) {
        return fadedAugmentationDots(gray, width, height, head, gap, false);
    }

    static List<Component> fadedAugmentationDots(
            byte[] gray, int width, int height, Component head, float gap, boolean intermediate) {
        long cutoffTones = intermediate ? fadedDotCutoffTones(gray, width, height, head, gap) : -1L;
        List<Component> result = new ArrayList<>();
        float minBodySpan = gap * .28f, maxBodySpan = gap * .68f;
        float minBodyArea = gap * gap * .055f;
        float minCoreSpan = gap * .18f, minCoreArea = gap * gap * .025f;
        float maxCenterOffset = gap * .15f;
        int lastBodyCutoff = -1, lastCoreCutoff = -1;
        List<Component> bodies = List.of(), cores = List.of();
        for (int level = 0; level < (intermediate ? 31 : 4); level++) {
            int bodyThreshold =
                    intermediate
                            ? 175 + level
                            : switch (level) {
                                case 0 -> 175;
                                case 1 -> 180;
                                case 2 -> 195;
                                default -> 205;
                            };
            if (intermediate
                    && (bodyThreshold == 175
                            || bodyThreshold == 180
                            || bodyThreshold == 195
                            || bodyThreshold == 205)) continue;
            int bodyCutoff = equivalentFadedDotCutoff(cutoffTones, bodyThreshold);
            if (bodyCutoff != lastBodyCutoff) {
                bodies = findDarkDotComponents(gray, width, height, head, gap, bodyCutoff);
                lastBodyCutoff = bodyCutoff;
            }
            int coreCutoff = equivalentFadedDotCutoff(cutoffTones, bodyThreshold - 25);
            // Keep one result per qualifying level, even when two levels share a mask.
            for (Component body : bodies) {
                float w = body.maxX() - body.minX() + 1, h = body.maxY() - body.minY() + 1;
                float narrow = Math.min(w, h), wide = Math.max(w, h);
                if (narrow < minBodySpan
                        || wide > maxBodySpan
                        || wide > narrow * 1.5f
                        || body.area() < minBodyArea
                        || body.area() < w * h * .55f
                        || body.area() >= w * h) continue;
                if (coreCutoff != lastCoreCutoff) {
                    cores = findDarkDotComponents(gray, width, height, head, gap, coreCutoff);
                    lastCoreCutoff = coreCutoff;
                }
                float minOwnedArea = body.area() * .25f, maxOwnedArea = body.area() * .85f;
                for (Component core : cores) {
                    float cw = core.maxX() - core.minX() + 1, ch = core.maxY() - core.minY() + 1;
                    if (core.minX() < body.minX()
                            || core.maxX() > body.maxX()
                            || core.minY() < body.minY()
                            || core.maxY() > body.maxY()
                            || Math.min(cw, ch) < minCoreSpan
                            || Math.max(cw, ch) > Math.min(cw, ch) * 1.5f + .5f
                            || core.area() < minCoreArea
                            || core.area() < minOwnedArea
                            || core.area() > maxOwnedArea
                            || Math.abs(core.centerX() - body.centerX()) > maxCenterOffset
                            || Math.abs(core.centerY() - body.centerY()) > maxCenterOffset) continue;
                    result.add(body);
                    break;
                }
            }
        }
        return result;
    }

    /** Record only tones that can change the mask across the faint-dot cutoffs. */
    private static long fadedDotCutoffTones(
            byte[] gray, int width, int height, Component head, float gap) {
        int left = Math.max(0, Math.round(head.maxX() + gap * .08f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * 2.3f));
        int top = Math.max(0, Math.round(head.centerY() - gap * .92f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .92f));
        long tones = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            for (int x = left; x <= right; x++) {
                int tone = (gray[row + x] & 255) - 150;
                if (tone > 0 && tone <= 55) tones |= 1L << tone;
            }
        }
        return tones;
    }

    private static int equivalentFadedDotCutoff(long tones, int cutoff) {
        long mask = (1L << (cutoff - 149)) - 1;
        return 150 + Math.max(0, 63 - Long.numberOfLeadingZeros(tones & mask));
    }

    /** A core inside another oval or continuing printed ink retains that complete owner. */
    static boolean shadedDotInkOwner(
            byte[] gray,
            int width,
            int height,
            Component dot,
            float gap,
            List<Component> heads,
            StaffPitchTrack track) {
        for (Component head : heads)
            if (dot.centerX() >= head.minX()
                    && dot.centerX() <= head.maxX()
                    && dot.centerY() >= head.minY()
                    && dot.centerY() <= head.maxY()) return true;
        int pad = Math.max(3, Math.round(gap * 2));
        int l = Math.max(0, dot.minX() - pad), r = Math.min(width - 1, dot.maxX() + pad);
        int t = Math.max(0, dot.minY() - Math.round(gap * .8f));
        int b = Math.min(height - 1, dot.maxY() + Math.round(gap * .8f));
        int localWidth = r - l + 1, localHeight = b - t + 1;
        int[] histogram = new int[256];
        int samples = 0;
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++) {
                histogram[gray[y * width + x] & 255]++;
                samples++;
            }
        int target = Math.max(1, (samples * 3 + 3) / 4), paper = 0, sum = histogram[0];
        while (sum < target && paper < 255) sum += histogram[++paper];
        int cutoff = paper - Math.max(25, Math.round(paper * .2f));
        boolean[] seen = new boolean[localWidth * localHeight];
        byte[] ruleProof = new byte[localWidth * 5];
        int[] queue = new int[seen.length];
        int size = 0, at = 0;
        for (int y = dot.minY(); y <= dot.maxY(); y++)
            for (int x = dot.minX(); x <= dot.maxX(); x++) {
                int q = (y - t) * localWidth + x - l;
                if ((gray[y * width + x] & 255) < cutoff) {
                    seen[q] = true;
                    queue[size++] = q;
                }
            }
        boolean left = false, right = false;
        while (at < size) {
            int q = queue[at++], x = q % localWidth, y = q / localWidth;
            left |= x + l <= dot.minX() - gap;
            right |= x + l >= dot.maxX() + gap;
            if (left && right) return true;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= localWidth || ny < 0 || ny >= localHeight) continue;
                    int next = ny * localWidth + nx, px = nx + l, py = ny + t;
                    if (seen[next] || (gray[py * width + px] & 255) >= cutoff) continue;
                    // A verified thin physical rule can connect a true dot after downsampling.
                    // Remove only independently corroborated rule ink from this ownership walk.
                    if (track != null && track.verified()) {
                        float[] frame = track.at(px);
                        float topRule = frame[0] - 4 * frame[1];
                        int rail = Math.round((py - topRule) / frame[1]);
                        if (rail >= 0
                                && rail < 5
                                && Math.abs(py - topRule - rail * frame[1]) <= frame[1] * .35f) {
                            int key = nx * 5 + rail;
                            if (ruleProof[key] == 0) {
                                int center = Math.round(topRule + rail * frame[1]);
                                int radius = Math.max(1, Math.round(frame[1] * .12f));
                                ruleProof[key] =
                                        (byte)
                                                (PrintedRuleInkOwnership.matchesWithNarrowReference(
                                                                gray,
                                                                width,
                                                                height,
                                                                px,
                                                                center - radius,
                                                                center + radius,
                                                                topRule,
                                                                frame[1],
                                                                0,
                                                                track)
                                                        ? 2
                                                        : 1);
                            }
                            if (ruleProof[key] == 2) continue;
                        }
                    }
                    boolean oval = false;
                    for (Component head : heads)
                        if (px >= head.minX()
                                && px <= head.maxX()
                                && py >= head.minY()
                                && py <= head.maxY()) {
                            oval = true;
                            break;
                        }
                    if (oval) continue;
                    seen[next] = true;
                    queue[size++] = next;
                }
        }
        return false;
    }

    /** Thresholding can isolate the darker crossing of a shaded stem and rule. */
    static boolean fadedStemFragment(
            byte[] gray, int width, int height, Component dot, float gap) {
        int cx = Math.round(dot.centerX()), cy = Math.round(dot.centerY());
        int band = Math.max(1, Math.round(gap * .12f)), flank = Math.max(2, Math.round(gap * .45f));
        int first = Math.max(Math.round(gap * .4f), (dot.maxY() - dot.minY() + 1) / 2 + 2);
        int last = Math.round(gap * 1.3f);
        if (last - first < 4
                || cx - band - flank < 0
                || cx + band + flank >= width
                || cy - last < 0
                || cy + last >= height) return false;
        int longSides = 0, shortSides = 0;
        int nearFirst = Math.max(2, (dot.maxY() - dot.minY() + 1) / 2 + 1),
                nearLast = Math.round(gap * .65f);
        for (int direction : new int[] {-1, 1}) {
            int support = 0;
            for (int distance = first; distance <= last; distance++) {
                int y = cy + direction * distance;
                for (int x = cx - band; x <= cx + band; x++) {
                    int ink = gray[y * width + x] & 255;
                    int paper =
                            Math.max(
                                    gray[y * width + x - flank] & 255,
                                    gray[y * width + x + flank] & 255);
                    if (ink <= 210 && paper >= ink + 12) {
                        support++;
                        break;
                    }
                }
            }
            if (support >= (last - first + 1) * .8f) longSides++;
            int nearSupport = 0;
            for (int distance = nearFirst; distance <= nearLast; distance++) {
                int y = cy + direction * distance;
                for (int x = cx - band; x <= cx + band; x++) {
                    int ink = gray[y * width + x] & 255;
                    int paper =
                            Math.max(
                                    gray[y * width + x - flank] & 255,
                                    gray[y * width + x + flank] & 255);
                    if (ink <= 210 && paper >= ink + 12) {
                        nearSupport++;
                        break;
                    }
                }
            }
            if (nearLast - nearFirst >= 3 && nearSupport >= (nearLast - nearFirst + 1) * .8f)
                shortSides++;
        }
        // A crossing near a stem tip has a shorter continuation on one side.
        // Require a long stem plus close, continuous support on both sides of the dot core.
        return longSides == 2 || (longSides >= 1 && shortSides == 2);
    }

    static List<Component> findDarkDotComponents(
            byte[] gray, int width, int height, Component head, float gap) {
        return findDarkDotComponents(gray, width, height, head, gap, 135);
    }

    static List<Component> findDarkDotComponents(
            byte[] gray, int width, int height, Component head, float gap, int threshold) {
        int left = Math.max(0, Math.round(head.maxX() + gap * .08f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * 2.3f));
        // Dots beside line notes sit in the next space (half a staff gap away). Include the
        // entire dot there; clipping its edge made the bounded-component guard discard it.
        int top = Math.max(0, Math.round(head.centerY() - gap * .92f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .92f));
        return darkDotComponentsInBox(gray, width, left, right, top, bottom, gap, threshold);
    }

    static List<Component> darkDotComponentsInBox(byte[] gray, int width,
            int left, int right, int top, int bottom, float gap, int threshold) {
        int localWidth = right - left + 1, localHeight = bottom - top + 1;
        // No component can be enclosed by a window without an interior.
        if (localWidth < 3 || localHeight < 3) return List.of();
        // A real dot can touch a thin staff rule after downsampling. Remove only
        // rows supported across the entire search width, never a rounded local mark.
        boolean[] ruleRows = null;
        if (threshold <= 70) {
            int maxRuleHeight = Math.max(2, Math.round(gap * .23f));
            int maxLight = localWidth - (int) Math.ceil(localWidth * .90f);
            int start = 0;
            for (int y = 0, row = top * width; y < localHeight; y++, row += width) {
                int light = 0;
                for (int pixel = row + left, end = row + right; pixel <= end; pixel++) {
                    if ((gray[pixel] & 255) > threshold && ++light > maxLight) break;
                }
                if (light <= maxLight) continue;
                if (y > start && y - start <= maxRuleHeight) {
                    if (ruleRows == null) ruleRows = new boolean[localHeight];
                    java.util.Arrays.fill(ruleRows, start, y, true);
                }
                start = y + 1;
            }
            if (localHeight > start && localHeight - start <= maxRuleHeight) {
                if (ruleRows == null) ruleRows = new boolean[localHeight];
                java.util.Arrays.fill(ruleRows, start, localHeight, true);
            }
        }
        int pixelCount = localWidth * localHeight;
        int rasterStart = top * width + left;
        int lastColumn = localWidth - 1, lastRow = localHeight - 1;
        float minRuleCutArea = gap * gap * .06f;
        boolean[] examined = null;
        int[] stack = null;
        List<Component> result = null;
        for (int originY = 0, localRow = 0, rasterRow = rasterStart;
                originY < localHeight;
                originY++, localRow += localWidth, rasterRow += width) {
            if (ruleRows != null && ruleRows[originY]) continue;
            int localEnd = localRow + localWidth;
            for (int localOrigin = localRow, rasterPixel = rasterRow;
                    localOrigin < localEnd;
                    localOrigin++, rasterPixel++) {
                if (examined != null && examined[localOrigin]) continue;
                if ((gray[rasterPixel] & 0xff) > threshold) {
                    if (examined != null) examined[localOrigin] = true;
                    continue;
                }
                if (examined == null) {
                    examined = new boolean[pixelCount];
                    java.util.Arrays.fill(examined, 0, localOrigin, true);
                    stack = new int[Math.min(32, pixelCount)];
                }
                int stackSize = 0;
                stack[stackSize++] = localOrigin;
                examined[localOrigin] = true;
                int area = 0, minX = lastColumn, maxX = 0, minY = originY, maxY = originY;
                long sumX = 0, sumY = 0;
                double momentX = 0, momentY = 0, momentXX = 0, momentYY = 0, momentXY = 0;
                boolean touchesBoundary = false;
                while (stackSize > 0) {
                    int current = stack[--stackSize];
                    int ly = current / localWidth, lx = current - ly * localWidth;
                    if (!touchesBoundary) {
                        touchesBoundary = lx == 0 || lx == lastColumn
                                || ly == 0 || ly == lastRow;
                        if (!touchesBoundary) {
                            area++;
                            sumX += lx;
                            sumY += ly;
                            double localX = lx, localY = ly;
                            momentX += localX;
                            momentY += localY;
                            momentXX += localX * localX;
                            momentYY += localY * localY;
                            momentXY += localX * localY;
                            minX = Math.min(minX, lx);
                            maxX = Math.max(maxX, lx);
                            maxY = Math.max(maxY, ly);
                        }
                    }
                    int firstX = Math.max(0, lx - 1), lastX = Math.min(lastColumn, lx + 1);
                    int firstY = Math.max(0, ly - 1), lastY = Math.min(lastRow, ly + 1);
                    // At most eight neighbors can be pushed from a single pixel.
                    if (stack.length - stackSize < 8 && stack.length < pixelCount) {
                        int growth = Math.max(8, stack.length);
                        stack = java.util.Arrays.copyOf(
                                stack, stack.length + Math.min(growth, pixelCount - stack.length));
                    }
                    int neighborRow = firstY * localWidth + firstX;
                    int rasterNeighbor = rasterStart + firstY * width + firstX;
                    for (int ny = firstY; ny <= lastY;
                            ny++, neighborRow += localWidth, rasterNeighbor += width) {
                        if (ruleRows != null && ruleRows[ny]) continue;
                        int next = neighborRow, raster = rasterNeighbor;
                        for (int nx = firstX; nx <= lastX; nx++, next++, raster++) {
                            if (examined[next]) continue;
                            examined[next] = true;
                            if ((gray[raster] & 0xff) > threshold) continue;
                            stack[stackSize++] = next;
                        }
                    }
                }
                // Flood the entire component so a clipped mark cannot leave a false dot.
                if (touchesBoundary) continue;
                // Removing a rule can expose the tiny end of a curved flag. A newly
                // separated mark needs a substantial round core to count as a dot.
                boolean ruleCut = ruleRows != null
                        && (ruleRows[minY - 1] || ruleRows[maxY + 1]);
                if (ruleCut && area < minRuleCutArea) continue;
                // Square bounds can hide a diagonal stroke. Require a round complete
                // ink body at this actual cutoff, using the existing dark-core law.
                // Scale covariance by population before comparing: division can round a
                // genuine three-pixel L-shaped dot past the exact ratio-three boundary.
                if (area >= 3) {
                    double xx = area * momentXX - momentX * momentX;
                    double yy = area * momentYY - momentY * momentY;
                    double xy = area * momentXY - momentX * momentY;
                    double spread = xx + yy;
                    if (spread > 0 && 4 * ((xx - yy) * (xx - yy) + 4 * xy * xy) > spread * spread)
                        continue;
                }
                if (result == null) result = new ArrayList<>();
                result.add(
                        new Component(
                                area,
                                left + minX,
                                left + maxX,
                                top + minY,
                                top + maxY,
                                (sumX + (long) area * left) / (float) area,
                                (sumY + (long) area * top) / (float) area));
            }
        }
        return result == null ? List.of() : result;
    }

    /** Three parallel slashes can sit above or below a stemless whole note. */
    static int[] detachedTremolo(
            byte[] gray, int width, int height, Component head, float gap) {
        if (gray == null) return null;
        int radius = Math.max(3, Math.round(gap * .4f));
        for (int bandThreshold : new int[] {55, 170}) {
            int edgeThreshold = bandThreshold == 55 ? 135 : 180;
            for (int direction : new int[] {1, -1})
                for (float shift : new float[] {0, -.15f, .15f})
                    for (float slope : new float[] {-.5f, -.35f, -.65f, -.8f}) {
                        int cx = Math.round(head.centerX() + shift * gap),
                                edge = direction > 0 ? head.maxY() : head.minY();
                        int a = edge + direction * Math.round(gap * .35f),
                                b = edge + direction * Math.round(gap * 3.4f);
                        int first = Math.max(radius + 1, Math.min(a, b)),
                                last = Math.min(height - radius - 2, Math.max(a, b));
                        if (cx - Math.round(gap * 1.2f) < 0 || cx + Math.round(gap * 1.2f) >= width)
                            continue;
                        List<int[]> bands = new ArrayList<>();
                        int run = 0;
                        for (int y = first; y <= last + 1; y++) {
                            int shade = 0;
                            if (y <= last)
                                for (int dx = -radius; dx <= radius; dx++)
                                    shade +=
                                            gray[(y + Math.round(slope * dx)) * width + cx + dx]
                                                    & 255;
                            // A light photocopy can preserve all three slanted strokes without
                            // any nearly-black pixels. Shape, spacing and bounded wings still
                            // have to prove the complete group; intensity alone is not a mark.
                            boolean ink = y <= last && shade < (radius * 2 + 1) * bandThreshold;
                            if (ink) run++;
                            else {
                                if (run >= 2 && run <= gap * .75f)
                                    bands.add(new int[] {y - run, y - 1});
                                run = 0;
                            }
                        }
                        for (int i = 0; i + 2 < bands.size(); i++) {
                            int[] one = bands.get(i),
                                    two = bands.get(i + 1),
                                    three = bands.get(i + 2);
                            float c1 = (one[0] + one[1]) * .5f,
                                    c2 = (two[0] + two[1]) * .5f,
                                    c3 = (three[0] + three[1]) * .5f;
                            if (c2 - c1 < gap * .45f
                                    || c2 - c1 > gap * 1.05f
                                    || c3 - c2 < gap * .45f
                                    || c3 - c2 > gap * 1.05f
                                    || Math.abs(c3 - 2 * c2 + c1) > gap * .3f
                                    || Math.abs((direction > 0 ? c1 : c3) - edge) > gap * 1.5f)
                                continue;
                            int diagonal = 0;
                            for (float center : new float[] {c1, c2, c3}) {
                                float left =
                                        verticalInkCenter(
                                                gray,
                                                width,
                                                height,
                                                cx - radius,
                                                Math.round(center - slope * radius),
                                                gap,
                                                edgeThreshold);
                                float right =
                                        verticalInkCenter(
                                                gray,
                                                width,
                                                height,
                                                cx + radius,
                                                Math.round(center + slope * radius),
                                                gap,
                                                edgeThreshold);
                                // Pixel-run centres are quantized to half pixels on small staves.
                                if (Float.isFinite(left)
                                        && Float.isFinite(right)
                                        && left - right >= Math.max(1, Math.floor(gap * .15f))
                                        && left - right <= gap * 1.2f) diagonal++;
                            }
                            if (diagonal < 2) continue;
                            // Horizontal rules and broad beams do not end near the note's centre.
                            boolean bounded = true;
                            for (float center : new float[] {c1, c2, c3})
                                for (int sign : new int[] {-1, 1}) {
                                    int x = cx + sign * Math.round(gap * 1.05f), dark = 0;
                                    int y = Math.round(center + slope * (x - cx));
                                    if (y < 2 || y >= height - 2) {
                                        bounded = false;
                                        continue;
                                    }
                                    for (int yy = Math.max(0, y - radius);
                                            yy <= Math.min(height - 1, y + radius);
                                            yy++) {
                                        dark =
                                                (gray[yy * width + x] & 255) < edgeThreshold
                                                        ? dark + 1
                                                        : 0;
                                        if (dark >= Math.max(4, Math.round(gap * .3f)))
                                            bounded = false;
                                    }
                                }
                            if (bounded)
                                return new int[] {
                                    cx - Math.round(gap * .95f),
                                    cx + Math.round(gap * .95f),
                                    one[0] - Math.round(gap * .45f),
                                    three[1] + Math.round(gap * .45f)
                                };
                        }
                    }
        }
        return null;
    }

    private static float verticalInkCenter(
            byte[] gray, int width, int height, int x, int y, float gap, int threshold) {
        if (y < 0 || y >= height || (gray[y * width + x] & 255) >= threshold) return Float.NaN;
        int top = y, bottom = y, limit = Math.round(gap * 1.2f);
        while (top > 0 && y - top < limit && (gray[(top - 1) * width + x] & 255) < threshold) top--;
        while (bottom < height - 1
                && bottom - y < limit
                && (gray[(bottom + 1) * width + x] & 255) < threshold) bottom++;
        if (y - top == limit || bottom - y == limit) return Float.NaN;
        return (top + bottom) * .5f;
    }
}
