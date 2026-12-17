// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Printed word numerals, staff ownership and recurring fingering evidence. */
final class PrintedFingeringWordEvidence {
    private PrintedFingeringWordEvidence() {}

    record WordDigit(int left, int top, int right, int bottom) {
        float x() { return (left + right) * .5f; }
        boolean agrees(WordDigit other) {
            return Math.abs(left - other.left) <= 1 && Math.abs(top - other.top) <= 1
                    && Math.abs(right - other.right) <= 1 && Math.abs(bottom - other.bottom) <= 1;
        }
    }

    record ObservedFingering(int digit, RuledFingerInk raw, RuledFingerInk normalized) {}

    record RuledFingerInk(BitSet visible, BitSet pixels) {
        boolean matches(RuledFingerInk other) {
            var observed = (BitSet) visible.clone();
            observed.and(other.visible);
            if (observed.cardinality() < 440) return false;
            var p = (BitSet) pixels.clone();
            p.and(observed);
            var q = (BitSet) other.pixels.clone();
            q.and(observed);
            var union = (BitSet) p.clone();
            union.or(q);
            p.and(q);
            return p.cardinality() >= union.cardinality() * .78f;
        }
    }

    static void includeWordSequences(List<Mark> marks, List<PlayingTechniqueDetector.Word> words,
            List<Head> heads, byte[] raw, byte[] gray, int width, int height) {
        if (raw == null || gray == null || raw.length != (long) width * height || gray.length != raw.length)
            return;
        for (var word : words) {
            String digits = word.text().replace(" ", "");
            if (!digits.matches("[1-4]{1,4}")) continue;
            var targets = new ArrayList<Mark>();
            int left = Math.round(word.left() * width), right = Math.round(word.right() * width);
            int top = Math.round(word.top() * height), bottom = Math.round(word.bottom() * height);
            if (left < 0 || top < 0 || right >= width || bottom >= height
                    || right - left < (digits.length() == 1 ? 13 : 24) || right - left > 175 || bottom - top < 12 || bottom - top > 52)
                continue;
            var first = wordDigits(raw, width, height, left, top, right, bottom);
            var second = wordDigits(gray, width, height, left, top, right, bottom);
            if (first.size() != digits.length() || second.size() != first.size()) continue;
            Head previous = null;
            for (int i = 0; i < first.size(); i++) {
                var box = first.get(i);
                int digit = digits.charAt(i) - '0';
                if (!box.agrees(second.get(i)) || !matchesWordDigit(raw, width, height, box, digit)
                        || !matchesWordDigit(gray, width, height, second.get(i), digit)) break;
                Head owner = uniqueWordDigitOwner(heads, box);
                if (owner == null || previous != null && (owner.index() != previous.index() + 1
                        || owner.note().measureIndex() != previous.note().measureIndex()
                        || owner.note().stemDirection() != previous.note().stemDirection())
                        || !ownsWordDigit(raw, width, height, owner, box)
                        || !ownsWordDigit(gray, width, height, owner, second.get(i))) break;
                var mark = new Mark(owner.index(), digit, Placement.ABOVE);
                if (digits.length() == 1 && marks.stream().noneMatch(old ->
                        old.noteIndex() == mark.noteIndex() && old.placement() == Placement.BELOW)) break;
                if (marks.stream().anyMatch(old -> old.noteIndex() == mark.noteIndex()
                        && old.placement() == mark.placement() && old.digit() != mark.digit())) break;
                targets.add(mark);
                previous = owner;
            }
            if (targets.size() == digits.length())
                for (var mark : targets) if (!marks.contains(mark)) marks.add(mark);
        }
    }

    static List<WordDigit> wordDigits(byte[] ink, int width, int height,
            int left, int top, int right, int bottom) {
        return RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                        165, () -> {}, () -> {}).components().stream()
                .filter(c -> c.top > top && c.bottom < bottom && c.left > left && c.right < right
                        && c.right - c.left >= 5 && c.right - c.left <= 27
                        && c.bottom - c.top >= 9 && c.bottom - c.top <= 30
                        && c.size() >= 45)
                .map(c -> new WordDigit(c.left, c.top, c.right, c.bottom))
                .sorted(Comparator.comparingInt(WordDigit::left)).toList();
    }

    private static boolean matchesWordDigit(byte[] ink, int width, int height, WordDigit box, int digit) {
        var read = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        return read != null && read.scores()[digit] >= .55f && read.best() - read.scores()[digit] <= .039f;
    }

    private static Head uniqueWordDigitOwner(List<Head> heads, WordDigit box) {
        Head owner = null;
        for (var head : heads) {
            var note = head.note();
            double gap = head.gap(), distance = head.y() - box.bottom();
            if (gap < 10 || gap > 24 || Math.abs(head.x() - box.x()) > .53 * gap
                    || distance < .80 * gap || distance > 6 * gap || head.harmonic()
                    || !ClosedMonophonicSixteenths.regularQuartetHead(note)
                    || note.tupletDivisor() != 1 || note.augmentationDots() != 0) continue;
            if (owner != null) return null;
            owner = head;
        }
        return owner;
    }

    static boolean ownsWordDigit(byte[] ink, int width, int height, Head head, WordDigit box) {
        float gap = (float) head.gap() * (8f / 8.2f);
        var budget = new PrintedBeamShafts.Budget(40000);
        var shafts = PrintedBeamShafts.at(ink, width, height, (float) head.x(), (float) head.y(), gap, budget);
        if (budget.refused() || shafts.size() > 1) return false;
        if (shafts.isEmpty()) {
            if (head.note().stemDirection() != 1) return false;
            var stem = PairedTremoloInk.stem(ink, width, height, head.x(), head.y(), gap, 1);
            return stem != null && upperDigitAtTip(box, gap, stem.endY())
                    && hasHorizontalBeamAtTip(ink, width, height, stem.x(), stem.endY(), gap);
        }
        var shaft = shafts.get(0);
        if (shaft.direction() != -head.note().stemDirection()) return false;
        return shaft.direction() < 0 ? upperDigitAtTip(box, gap, shaft.endY())
                : head.y() - box.bottom() <= gap * 2.65f;
    }

    static boolean upperDigitAtTip(WordDigit box, float gap, int tip) {
        return box.bottom() <= tip + gap * .13f && tip - box.bottom() <= gap * 1.6f;
    }

    static boolean hasHorizontalBeamAtTip(byte[] ink, int width, int height, int x, int y, float gap) {
        int reach = Math.round(.65f * gap), vertically = Math.round(.24f * gap);
        if (x < reach || x + reach >= width || y < vertically || y + vertically >= height) return false;
        for (int side : new int[] {-1, 1}) {
            int confirmedRows = 0;
            for (int row = y - vertically; row <= y + vertically; row++) {
                int dark = 0;
                for (int d = 3; d <= reach; d++)
                    if ((ink[row * width + x + side * d] & 255) < 155) dark++;
                if (dark >= .84f * (reach - 2)) confirmedRows++;
            }
            if (confirmedRows >= Math.max(3, Math.round(.20f * gap))) return true;
        }
        return false;
    }

    static void includeStaffRuleFingerings(List<Mark> marks, List<Head> heads,
            byte[] raw, byte[] normalized, int width, int height) {
        includeStaffRuleFingerings(marks, heads, raw, normalized, width, height, List.of());
    }

    static void includeStaffRuleFingerings(List<Mark> marks, List<Head> heads,
            byte[] raw, byte[] normalized, int width, int height, List<ObservedFingering> references) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return;
        var indexes = new HashMap<Integer, Head>();
        for (var head : heads) indexes.put(head.index(), head);
        var upper = new HashSet<Integer>();
        for (var mark : marks) if (mark.placement() == Placement.ABOVE) upper.add(mark.noteIndex());
        for (var head : heads) {
            if (upper.contains(head.index()) || head.harmonic()
                    || !ClosedMonophonicSixteenths.regularQuartetHead(head.note())
                    || head.note().tupletDivisor() != 1 || head.note().augmentationDots() != 0
                    || head.gap() < 10 || head.gap() > 24) continue;
            int anchors = 0;
            for (int index = head.index() - 3; index <= head.index() + 3; index++) {
                Head neighbor = indexes.get(index);
                if (neighbor != null && upper.contains(index)
                        && Math.abs(neighbor.note().measureIndex() - head.note().measureIndex()) <= 1
                        && neighbor.note().stemDirection() == head.note().stemDirection()
                        && Math.abs(head.top() - neighbor.top()) < .25 * head.gap()
                        && Math.abs(head.bottom() - neighbor.bottom()) < .25 * head.gap()
                        && Math.abs(head.x() - neighbor.x()) < 7.5 * head.gap()) anchors++;
            }
            if (anchors < 2) continue;
            int first = readStaffRuleFingering(raw, width, height, head, references, false);
            if (first != 0 && first == readStaffRuleFingering(normalized, width, height, head, references, true))
                marks.add(new Mark(head.index(), first, Placement.ABOVE));
        }
    }

    private static int readStaffRuleFingering(byte[] pixels, int width, int height, Head head,
            List<ObservedFingering> references, boolean normalized) {
        double gap = head.gap();
        int x = (int) Math.round(head.x()), y = (int) Math.round(head.top() + 2.1 * gap);
        int near = (int) Math.round(.70 * gap), far = (int) Math.round(1.25 * gap);
        int radius = (int) Math.round(.24 * gap);
        if (x < far || x + far >= width || y - 2 * gap < 0 || y + gap >= height) return 0;
        int first = -1, last = -1;
        for (int row = y - radius; row <= y + radius; row++) {
            int left = 0, right = 0;
            for (int dx = near; dx <= far; dx++) {
                if ((pixels[row * width + x - dx] & 255) < 155) left++;
                if ((pixels[row * width + x + dx] & 255) < 155) right++;
            }
            if (Math.min(left, right) < .75 * (far - near + 1)) continue;
            if (last >= 0 && row != last + 1) return 0;
            if (first < 0) first = row;
            last = row;
        }
        int lineThickness = last - first + 1;
        if (first < 0 || lineThickness < 2 || lineThickness > Math.max(3, Math.round(.22 * gap))) return 0;
        int left = x - (int) Math.round(.76 * gap), right = 2 * x - left;
        int top = first - (int) Math.round(.99 * gap), bottom = last + (int) Math.round(.47 * gap);
        if (head.note().stemDirection() == 1) {
            var stem = PairedTremoloInk.stem(pixels, width, height, head.x(), head.y(), gap * 8 / 8.2, 1);
            if (stem == null) return 0;
            right = Math.min(right, stem.x() - 2);
            bottom = Math.min(bottom, stem.endY() - 2);
        }
        if (right <= x || bottom <= last + 2) return 0;
        var mask = new BitSet();
        for (int row = first; row <= last; row++) mask.set(row * width + left, row * width + right + 1);
        for (int row : new int[] {first - 1, last + 1}) {
            int rowOffset = row * width;
            for (int col = left; col < x && (pixels[rowOffset + col] & 255) < 182; col++)
                mask.set(rowOffset + col);
            for (int col = right; col > x && (pixels[rowOffset + col] & 255) < 182; col--)
                mask.set(rowOffset + col);
        }
        int observedLeft = right, observedRight = left, observedTop = bottom, observedBottom = top;
        int above = 0, below = 0;
        for (int row = top; row <= bottom; row++) {
            if (row >= first && row <= last) continue;
            for (int col = left; col <= right; col++) {
                if (mask.get(row * width + col) || (pixels[row * width + col] & 255) >= 165) continue;
                observedLeft = Math.min(observedLeft, col);
                observedRight = Math.max(observedRight, col);
                observedTop = Math.min(observedTop, row);
                observedBottom = Math.max(observedBottom, row);
                if (row < first) above++; else below++;
            }
        }
        if (Math.min(above, below) < 12 || observedLeft <= left || observedRight >= right
                || observedTop <= top || head.y() - observedBottom < .85 * gap)
            return 0;
        if (references.isEmpty()) {
            float bestMargin = 0;
            int digit = 0;
            for (int l = Math.max(left, observedLeft - 4); l <= observedLeft + 1; l++)
                for (int t = Math.max(top, observedTop - 3); t <= observedTop + 1; t++)
                    for (int r = observedRight - 1; r <= Math.min(right, observedRight + 1); r++)
                        for (int b = observedBottom - 1; b <= Math.min(bottom, observedBottom + 2); b++) {
                            var read = JoinedDigitTemplates.inspect(pixels, width, height, mask, l, t, r, b, () -> {});
                            if (read == null || read.independentInk() < 24) continue;
                            int winner = 0;
                            for (int d = 1; d < read.scores().length; d++)
                                if (read.scores()[d] > read.scores()[winner]) winner = d;
                            if (winner < 1 || winner > 3) continue;
                            float margin = read.best() - read.runner();
                            if (read.best() < (winner == 1 ? .49f : .61f)
                                    || margin < (winner == 1 ? .18f : .055f) || margin <= bestMargin
                                    || !ownsWordDigit(pixels, width, height, head, new WordDigit(l, t, r, b))) continue;
                            bestMargin = margin;
                            digit = winner;
                        }
            return digit;
        }
        int digit = 0;
        WordDigit strongestBox = null;
        double strongest = 0;
        for (int l = Math.max(left, observedLeft - 2); l <= observedLeft + 1; l++)
            for (int t = Math.max(top, observedTop - 2); t <= observedTop + 1; t++)
                for (int r = observedRight - 4; r <= Math.min(right, observedRight + 1); r++)
                    for (int b = observedBottom - 1; b <= Math.min(bottom, observedBottom + 1); b++) {
                        if (r - l < .62 * gap) continue;
                        var candidate = ruledFingerInk(pixels, width, mask, l, t, r, b);
                        for (int n = 1; n <= 4; n++) {
                            double proof = observedDigitAgreement(candidate, references, normalized, n);
                            if (proof > strongest) {
                                strongest = proof;
                                digit = n;
                                strongestBox = new WordDigit(l, t, r, b);
                            }
                        }
                    }
        return strongestBox != null && ownsWordDigit(pixels, width, height, head, strongestBox) ? digit : 0;
    }

    static List<ObservedFingering> observedFingeringSamples(List<PlayingTechniqueDetector.Word> words,
            List<Head> heads, List<Mark> marks, byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return List.of();
        var established = new HashMap<Integer, Integer>();
        for (var mark : marks)
            if (mark.placement() == Placement.ABOVE) established.put(mark.noteIndex(), mark.digit());
        var seen = new HashSet<Integer>();
        var samples = new ArrayList<ObservedFingering>();
        for (var word : words) {
            String digits = word.text().replace(" ", "");
            if (!digits.matches("[1-4]{1,4}")) continue;
            int l = Math.round(word.left() * width), t = Math.round(word.top() * height);
            int r = Math.round(word.right() * width), b = Math.round(word.bottom() * height);
            if (l < 0 || r >= width || t < 0 || b >= height
                    || r - l < 13 || r - l > 175 || b - t < 12 || b - t > 52) continue;
            var a = wordDigits(raw, width, height, l, t, r, b);
            var c = wordDigits(normalized, width, height, l, t, r, b);
            if (a.size() != digits.length() || c.size() != a.size()) continue;
            for (int i = 0; i < a.size(); i++) {
                var first = a.get(i);
                var second = c.get(i);
                int digit = digits.charAt(i) - '0';
                Head h = uniqueWordDigitOwner(heads, first);
                if (h == null || established.getOrDefault(h.index(), 0) != digit || seen.contains(h.index())
                        || !first.agrees(second)
                        || !matchesWordDigit(raw, width, height, first, digit)
                        || !matchesWordDigit(normalized, width, height, second, digit)
                        || !ownsWordDigit(raw, width, height, h, first)
                        || !ownsWordDigit(normalized, width, height, h, second)) continue;
                seen.add(h.index());
                samples.add(new ObservedFingering(digit,
                        ruledFingerInk(raw, width, new BitSet(), first.left(), first.top(), first.right(), first.bottom()),
                        ruledFingerInk(normalized, width, new BitSet(), second.left(), second.top(), second.right(), second.bottom())));
            }
        }
        return samples;
    }

    private static double observedDigitAgreement(RuledFingerInk glyph, List<ObservedFingering> references,
            boolean normalized, int digit) {
        float best = 0, corroborating = 0, rival = 0;
        boolean hasRival = false;
        for (var sample : references) {
            var ref = normalized ? sample.normalized() : sample.raw();
            var visible = (BitSet) ref.pixels().clone();
            visible.and(glyph.visible());
            var shared = (BitSet) visible.clone();
            shared.and(glyph.pixels());
            int overlap = shared.cardinality();
            float likeness = overlap / (float) Math.max(1, visible.cardinality() + glyph.pixels().cardinality() - overlap);
            if (sample.digit() != digit) {
                rival = Math.max(rival, likeness);
                hasRival = true;
            } else if (likeness > best) {
                corroborating = best;
                best = likeness;
            } else corroborating = Math.max(corroborating, likeness);
        }
        return hasRival && best >= .79f && corroborating >= .75f && (best + corroborating) * .5 - rival >= .11f
                ? (best + corroborating) * .5 - rival : 0;
    }

    static void includeOpposedQuartetFingerings(List<Mark> marks, List<Head> heads,
            byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return;
        var upper = new HashSet<Integer>();
        var lower = new HashSet<Integer>();
        for (var mark : marks)
            (mark.placement() == Placement.ABOVE ? upper : lower).add(mark.noteIndex());
        var byScoreOrder = heads.stream().sorted(Comparator.comparingInt(Head::index)).toList();
        for (int start = 0; start + 3 < byScoreOrder.size(); start++) {
            Head opening = byScoreOrder.get(start);
            if (!upper.contains(opening.index())) continue;
            var quartet = byScoreOrder.subList(start, start + 4);
            if (quartet.stream().noneMatch(h -> lower.contains(h.index()))) continue;
            boolean owned = true;
            for (int slot = 0; slot < quartet.size(); slot++) {
                Head head = quartet.get(slot);
                if (head.index() != opening.index() + slot
                        || head.note().measureIndex() != opening.note().measureIndex()
                        || !upper.contains(head.index()) || head.harmonic()
                        || head.note().stemDirection() != 1
                        || !ClosedMonophonicSixteenths.regularQuartetHead(head.note())
                        || head.note().tupletDivisor() != 1 || head.note().augmentationDots() != 0
                        || head.gap() < 10 || head.gap() > 24
                        || slot > 0 && (head.x() <= quartet.get(slot - 1).x()
                                || head.x() - quartet.get(slot - 1).x() > 3 * head.gap())) {
                    owned = false;
                    break;
                }
            }
            if (!owned) continue;
            var added = new ArrayList<Mark>();
            for (var head : quartet) {
                if (lower.contains(head.index())) continue;
                int first = readDetachedLowerFingering(raw, width, height, head);
                if (first < 0 || first != readDetachedLowerFingering(normalized, width, height, head)) {
                    owned = false;
                    break;
                }
                added.add(new Mark(head.index(), first, Placement.BELOW));
            }
            if (owned) for (var mark : added) {
                marks.add(mark);
                lower.add(mark.noteIndex());
            }
        }
    }

    private static int readDetachedLowerFingering(byte[] pixels, int width, int height, Head head) {
        double gap = head.gap();
        int left = (int) Math.round(head.x() - .64 * gap), right = (int) Math.round(head.x() + .64 * gap);
        int top = (int) Math.round(head.y() + .57 * gap), bottom = (int) Math.round(head.y() + 2.25 * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return -1;
        var boxes = wordDigits(pixels, width, height, left, top, right, bottom);
        if (boxes.size() != 1) return -1;
        var box = boxes.get(0);
        if (Math.abs(box.x() - head.x()) > .30 * gap
                || box.bottom() - box.top() < .65 * gap
                || !ownsUpperShaft(pixels, width, height, head)) return -1;
        var read = JoinedDigitTemplates.inspect(pixels, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        if (read == null) return -1;
        if (read.digit() >= 0 && read.digit() <= 4) return read.digit();
        if (read.scores()[0] == read.best() && read.best() >= .69f && read.best() - read.runner() >= .045f
                && hasClosedZeroCounter(pixels, width, box)) return 0;
        return -1;
    }

    private static boolean hasClosedZeroCounter(byte[] pixels, int width, WordDigit box) {
        int center = Math.round(box.x());
        int glyphHeight = box.bottom() - box.top() + 1;
        if ((pixels[(box.top() + 2) * width + center] & 255) >= 165
                || (pixels[(box.bottom() - 2) * width + center] & 255) >= 165) return false;
        int first = box.top() + glyphHeight / 4;
        int last = box.bottom() - glyphHeight / 4;
        for (int row = first; row <= last; row++) {
            int offset = row * width;
            if ((pixels[offset + center] & 255) < 185) return false;
            boolean left = false, right = false;
            for (int col = box.left(); col < center - 1; col++) left |= (pixels[offset + col] & 255) < 155;
            for (int col = center + 2; col <= box.right(); col++) right |= (pixels[offset + col] & 255) < 155;
            if (!left || !right) return false;
        }
        return true;
    }

    static boolean ownsUpperShaft(byte[] pixels, int width, int height, Head head) {
        float gap = (float) head.gap() * (8f / 8.2f);
        var budget = new PrintedBeamShafts.Budget(40000);
        var shafts = PrintedBeamShafts.at(pixels, width, height, (float) head.x(), (float) head.y(), gap, budget);
        if (budget.refused() || shafts.size() > 1) return false;
        if (!shafts.isEmpty()) return shafts.get(0).direction() < 0;
        var stem = PairedTremoloInk.stem(pixels, width, height, head.x(), head.y(), gap, 1);
        return stem != null && hasHorizontalBeamAtTip(pixels, width, height, stem.x(), stem.endY(), gap);
    }

    static void includeDetachedQuartetFingering(List<Mark> marks, List<Head> heads,
            ScorePageInterpretation score, byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return;
        var indexed = new Head[score.notes().size()];
        for (var head : heads) indexed[head.index()] = head;
        var upper = new HashSet<Integer>();
        for (var mark : marks) if (mark.placement() == Placement.ABOVE) upper.add(mark.noteIndex());
        for (var beam : score.beamSource().resolve().groups()) {
            if (beam.source().tupletMark() != null || !beam.source().bridges().equals(List.of(3, 3, 3))
                    || !beam.source().hooks().isEmpty() || beam.columns().size() != 4) continue;
            Head missing = null;
            int known = 0;
            for (var column : beam.columns()) {
                if (!column.usable() || column.owners().size() != 1) break;
                var h = indexed[column.owners().get(0)];
                if (h == null || h.harmonic() || !ClosedMonophonicSixteenths.regularQuartetHead(h.note())
                        || h.note().stemDirection() != 1 || h.note().tupletDivisor() != 1
                        || h.note().augmentationDots() != 0 || h.gap() < 10 || h.gap() > 24) break;
                if (upper.contains(h.index())) known++;
                else if (missing == null) missing = h;
                else break;
            }
            if (missing == null || known != 3) continue;
            int first = readDetachedQuartetDigit(raw, width, height, missing);
            if (first > 0 && first == readDetachedQuartetDigit(normalized, width, height, missing)) {
                marks.add(new Mark(missing.index(), first, Placement.ABOVE));
                upper.add(missing.index());
            }
        }
    }

    private static int readDetachedQuartetDigit(byte[] pixels, int width, int height, Head head) {
        float gap = (float) (head.gap() * 8 / 8.2);
        var budget = new PrintedBeamShafts.Budget(40000);
        var shafts = PrintedBeamShafts.at(pixels, width, height, (float) head.x(), (float) head.y(), gap, budget);
        if (budget.refused() || shafts.size() != 1 || shafts.get(0).direction() >= 0) return 0;
        int first = (int) Math.round(head.x() - .64 * gap), last = (int) Math.round(head.x() + .64 * gap);
        int tip = shafts.get(0).endY();
        int top = tip - Math.round(2.1f * gap), bottom = tip - 2;
        if (first < 0 || last >= width || top < 0 || bottom >= height) return 0;
        var boxes = wordDigits(pixels, width, height, first, top, last, bottom);
        if (boxes.size() != 1) return 0;
        var box = boxes.get(0);
        if (Math.abs(box.x() - head.x()) > .30 * gap || !upperDigitAtTip(box, gap, tip)) return 0;
        var read = JoinedDigitTemplates.inspect(pixels, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        return read != null && read.digit() > 0 && read.digit() <= 4 && read.best() >= .71f
                && read.best() - read.runner() >= .17f ? read.digit() : 0;
    }

    static void includeHighLedgerQuartetFingerings(List<Mark> marks, List<Head> heads,
            ScorePageInterpretation score, byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return;
        var indexed = new Head[score.notes().size()];
        for (var head : heads) indexed[head.index()] = head;
        var retained = new HashMap<Integer, Integer>();
        for (var mark : marks)
            if (mark.placement() == Placement.ABOVE) retained.put(mark.noteIndex(), mark.digit());
        var rows = new HashMap<Integer, List<Head>>();
        var descendingMeasures = new HashMap<Integer, Boolean>();
        for (var beam : score.beamSource().resolve().groups()) {
            if (beam.source().tupletMark() != null || !beam.source().bridges().equals(List.of(3, 3, 3))
                    || !beam.source().hooks().isEmpty() || beam.columns().size() != 4) continue;
            var quartet = new ArrayList<Head>();
            for (var column : beam.columns()) {
                if (!column.usable() || column.owners().size() != 1) break;
                var h = indexed[column.owners().get(0)];
                if (h == null || h.harmonic() || h.note().staffStep() < 7
                        || (h.note().staffStep() < 11
                                && !descendingMeasures.computeIfAbsent(h.note().measureIndex(),
                                        measure -> descendingSixteenthMeasure(score, measure)))
                        || !ClosedMonophonicSixteenths.regularQuartetHead(h.note())
                        || h.note().stemDirection() != -1 || h.note().tupletDivisor() != 1
                        || h.note().augmentationDots() != 0 || h.gap() < 10 || h.gap() > 24
                        || !quartet.isEmpty() && h.note().measureIndex() != quartet.get(0).note().measureIndex())
                    break;
                quartet.add(h);
            }
            if (quartet.size() == 4 && quartet.stream().anyMatch(h -> retained.containsKey(h.index())))
                rows.computeIfAbsent(quartet.get(0).note().measureIndex(), unused -> new ArrayList<>()).addAll(quartet);
        }
        for (var row : rows.values()) {
            if (row.size() < 8 || row.stream().filter(h -> retained.containsKey(h.index())).count() < 4) continue;
            boolean descending = descendingMeasures.getOrDefault(row.get(0).note().measureIndex(), false);
            var examples = new ArrayList<ObservedFingering>();
            var alignedExamples = new ArrayList<ObservedFingering>();
            for (var h : row) {
                Integer digit = retained.get(h.index());
                if (digit == null || digit == 0) continue;
                var a = highLedgerDigit(raw, width, height, h, false);
                var b = highLedgerDigit(normalized, width, height, h, false);
                boolean centered = a != null && b != null && a.agrees(b);
                if (!centered && descending && digit == 3) {
                    a = highLedgerDigit(raw, width, height, h, true);
                    b = highLedgerDigit(normalized, width, height, h, true);
                }
                if (a == null || b == null || !a.agrees(b)) continue;
                var example = new ObservedFingering(digit,
                        ruledFingerInk(raw, width, new BitSet(), a.left(), a.top(), a.right(), a.bottom()),
                        ruledFingerInk(normalized, width, new BitSet(), b.left(), b.top(), b.right(), b.bottom()));
                if (centered) examples.add(example);
                if (descending) alignedExamples.add(example);
            }
            for (var h : row) {
                if (retained.containsKey(h.index())) continue;
                var a = highLedgerDigit(raw, width, height, h, false);
                var b = highLedgerDigit(normalized, width, height, h, false);
                if (a == null || b == null || !a.agrees(b)) continue;
                int digit = readHighLedgerDigit(raw, width, height, a, examples, alignedExamples, false);
                if (digit > 0 && digit == readHighLedgerDigit(normalized, width, height, b, examples, alignedExamples, true))
                    marks.add(new Mark(h.index(), digit, Placement.ABOVE));
            }
        }
    }

    private static boolean descendingSixteenthMeasure(ScorePageInterpretation score, int measure) {
        if (measure < 0 || measure >= score.measures().size()
                || score.measures().get(measure).cadenceQuarterBeats() != 0
                || score.rests().stream().anyMatch(rest -> rest.measureIndex() == measure))
            return false;
        var notes = score.notes().stream().filter(note -> note.measureIndex() == measure)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        if (notes.size() != 12 || notes.get(0).positionInMeasure() > .15f
                || notes.get(11).positionInMeasure() < .85f || notes.get(0).staffStep() < 11
                || notes.get(0).staffStep() - notes.get(11).staffStep() < 4)
            return false;
        int previous = notes.get(0).staffStep();
        for (var note : notes) {
            if (!ClosedMonophonicSixteenths.regularQuartetHead(note) || note.stemDirection() != -1
                    || note.tupletDivisor() != 1 || note.augmentationDots() != 0
                    || note.staffStep() > previous || previous - note.staffStep() > 2)
                return false;
            previous = note.staffStep();
        }
        return true;
    }

    static WordDigit highLedgerDigit(byte[] ink, int width, int height, Head h, boolean reference) {
        float gap = (float) (h.gap() * 8 / 8.2);
        var budget = new PrintedBeamShafts.Budget(40000);
        var shafts = PrintedBeamShafts.at(ink, width, height, (float) h.x(), (float) h.y(), gap, budget);
        if (budget.refused() || shafts.size() != 1 || shafts.get(0).direction() <= 0) return null;
        // Only an already owned reference can use the wider crop.
        float radius = reference ? .94f : .70f;
        int l = (int) Math.round(h.x() - radius * gap), r = (int) Math.round(h.x() + radius * gap);
        int t = (int) Math.round(h.y() - 2.60 * gap), b = (int) Math.round(h.y() - .57 * gap);
        if (l < 0 || t < 0 || r >= width || b >= height) return null;
        var boxes = wordDigits(ink, width, height, l, t, r, b);
        if (boxes.size() != 1) return null;
        var shape = boxes.get(0);
        float separation = reference ? 1.34f : h.note().staffStep() >= 11 ? 1.12f : 1.24f;
        return Math.abs(shape.x() - h.x()) <= (reference ? .41f : .29f) * gap
                && h.y() - shape.bottom() <= separation * gap ? shape : null;
    }

    static int readHighLedgerDigit(byte[] ink, int width, int height, WordDigit box,
            List<ObservedFingering> references, List<ObservedFingering> alignedExamples, boolean normalized) {
        var empty = new BitSet();
        var read = JoinedDigitTemplates.inspect(ink, width, height, empty,
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        if (read == null) return 0;
        if (read.digit() >= 1 && read.digit() <= 4 && read.best() >= .60f
                && read.best() - read.runner() >= .083f) return read.digit();
        if (read.scores()[3] == read.best() && read.best() >= .73f && read.best() - read.runner() >= .06f)
            return 3;
        var shape = ruledFingerInk(ink, width, empty, box.left(), box.top(), box.right(), box.bottom());
        double best = 0;
        int digit = 0;
        for (int candidate = 1; candidate <= 4; candidate++) {
            if (read.scores()[candidate] < .55f || read.best() - read.scores()[candidate] > .07f) continue;
            double proof = observedDigitAgreement(shape, references, normalized, candidate);
            if (proof > best) {
                digit = candidate;
                best = proof;
            }
        }
        if (digit == 0 && !alignedExamples.isEmpty() && read.scores()[3] >= .61f
                && (read.scores()[3] == read.best() || read.scores()[8] == read.best())
                && alignsWithObservedThrees(shape, alignedExamples, normalized)) return 3;
        return digit;
    }

    private static boolean alignsWithObservedThrees(RuledFingerInk glyph,
            List<ObservedFingering> references, boolean normalized) {
        double best = 0, second = 0, rival = 0;
        for (var sample : references) {
            var ref = normalized ? sample.normalized() : sample.raw();
            int bestShared = 0;
            for (int shiftY = -2; shiftY <= 2; shiftY++) {
                for (int shiftX = -1; shiftX <= 1; shiftX++) {
                    int shared = 0;
                    for (int at = glyph.pixels().nextSetBit(0); at >= 0; at = glyph.pixels().nextSetBit(at + 1)) {
                        int x = at % 20 + shiftX, y = at / 20 + shiftY;
                        if (x >= 0 && x < 20 && y >= 0 && y < 32 && ref.pixels().get(y * 20 + x))
                            shared++;
                    }
                    bestShared = Math.max(bestShared, shared);
                }
            }
            double likeness = bestShared / (double) Math.max(1,
                    glyph.pixels().cardinality() + ref.pixels().cardinality() - bestShared);
            if (sample.digit() != 3) rival = Math.max(rival, likeness);
            else if (likeness > best) {
                second = best;
                best = likeness;
            } else second = Math.max(second, likeness);
        }
        return best >= .75 && second >= .72 && rival > 0 && (best + second) / 2 - rival >= .10;
    }

    static RuledFingerInk ruledFingerInk(byte[] ink, int width, BitSet excluded,
            int l, int t, int r, int b) {
        var visible = new BitSet(640);
        var pixels = new BitSet(640);
        for (int dy = 0; dy < 32; dy++) for (int dx = 0; dx < 20; dx++) {
            int x = l + Math.min(r - l, (2 * dx + 1) * (r - l + 1) / 40);
            int y = t + Math.min(b - t, (2 * dy + 1) * (b - t + 1) / 64);
            int at = y * width + x;
            int index = dy * 20 + dx;
            if (excluded.get(at)) continue;
            visible.set(index);
            if ((ink[at] & 255) <= 165) pixels.set(index);
        }
        return new RuledFingerInk(visible, pixels);
    }
    /** Read below-staff digits under a closed dotted-sixteenth run. */
    static void includeDownstemDottedSixteenthFingerings(List<Mark> marks, List<Head> heads,
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            byte[] raw, byte[] normalized, int width, int height) {
        if (raw == null || normalized == null || raw == normalized || raw.length != (long) width * height
                || normalized.length != raw.length || words.isEmpty()) return;
        var perBar = new HashMap<Integer, List<Head>>();
        for (var head : heads)
            perBar.computeIfAbsent(head.note().measureIndex(), ignored -> new ArrayList<>()).add(head);
        var meter = new ScoreMeterMap(4, score.meterChanges());
        var existing = new HashSet<Integer>();
        for (var mark : marks) if (mark.placement() == Placement.BELOW) existing.add(mark.noteIndex());
        for (var bar : perBar.entrySet()) {
            var lane = bar.getValue();
            if (lane.size() != 12 || meter.beatsInMeasure(bar.getKey()) != 3
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == bar.getKey())) continue;
            lane.sort(Comparator.comparingDouble(Head::x));
            if (descendingDottedSixteenths(lane)) {
                includeDescendingDottedSixteenthFingerings(marks, lane, words, raw, normalized, width, height);
                continue;
            }
            if (!ascendingDottedSixteenths(lane)) {
                if (score.measures().get(bar.getKey()).cadenceQuarterBeats() == 0
                        && opposedDottedFingeringOwners(lane))
                    includeOpposedDottedSixteenthFingerings(
                            marks, existing, lane, words, raw, normalized, width, height);
                continue;
            }
            var row = new ArrayList<Mark>();
            int anchors = 0;
            for (var head : lane) {
                var a = digitBelowDownstem(raw, width, height, head, words);
                var b = digitBelowDownstem(normalized, width, height, head, words);
                if (a == null || b == null || a.digit() != b.digit() || !a.box().agrees(b.box())) continue;
                if (a.ocr() && b.ocr()) anchors++;
                if (!existing.contains(head.index())) row.add(new Mark(head.index(), a.digit(), Placement.BELOW));
            }
            if (anchors >= 2) marks.addAll(row);
        }
    }

    private static boolean ascendingDottedSixteenths(List<Head> lane) {
        int previous = Integer.MIN_VALUE;
        for (int i = 0; i < lane.size(); i++) {
            var h = lane.get(i);
            var n = h.note();
            boolean dotted = i % 2 == 0;
            if (!PrintedFingeringDigits.ordinaryAttack(h) || n.stemDirection() != -1 || n.staffStep() < previous
                    || n.tupletDivisor() != 1 || n.beamCount() < 2 || n.beamCount() > 3
                    || n.unbeamedDurationBeats() != 0 || n.augmentationDots() != (dotted ? 1 : 0))
                return false;
            if (i > 0 && (h.x() - lane.get(i - 1).x() < 1.4 * h.gap()
                    || h.x() - lane.get(i - 1).x() > 3.7 * h.gap())) return false;
            previous = n.staffStep();
        }
        return true;
    }

    private record DownstemDigit(int digit, WordDigit box, boolean ocr) {}

    private static DownstemDigit digitBelowDownstem(byte[] ink, int width, int height, Head head,
            List<PlayingTechniqueDetector.Word> words) {
        var ruled = digitBelowDownstem(ink, width, height, head, words, false);
        return ruled != null ? ruled : digitBelowDownstem(ink, width, height, head, words, true);
    }

    private static DownstemDigit digitBelowDownstem(byte[] ink, int width, int height, Head head,
            List<PlayingTechniqueDetector.Word> words, boolean detached) {
        float gap = (float) (head.gap() * 8 / 8.2);
        if (gap < 10 || gap > 25) return null;
        float floor = (float) (head.y() + head.note().staffStep() * gap * .5f);
        var stem = PairedTremoloInk.stem(ink, width, height, head.x(), head.y(), gap, -1);
        if (stem == null) return null;
        int left = (int) Math.round(head.x() - .83 * gap), right = (int) Math.round(head.x() + .83 * gap);
        int top = Math.max(Math.round(stem.endY() + .30f * gap), Math.round(floor - .85f * gap));
        if (detached) {
            int row = lastPrintedRule(ink, width, height, left, right, floor, gap);
            if (row < 0) return null;
            floor = row;
            top = Math.max(Math.round(stem.endY() + .30f * gap), row + Math.round(.18f * gap));
        }
        int bottom = Math.round(floor + (detached ? 2.78f : 3.35f) * gap), flank = Math.round(.54f * gap);
        if (left < flank || right + flank >= width || top < 0 || bottom >= height || top >= bottom) return null;
        var mask = new BitSet();
        int l = right, r = left, t = bottom, b = top;
        int lowestRule = -1;
        for (int y = top; y <= bottom; y++) {
            float rule = (floor - y) / gap;
            if (rule > -.26f && rule < 1.26f && Math.abs(rule - Math.round(rule)) < .26f) {
                int before = 0, after = 0;
                for (int dx = 1; dx <= flank; dx++) {
                    if ((ink[y * width + left - dx] & 255) < 195) before++;
                    if ((ink[y * width + right + dx] & 255) < 195) after++;
                }
                if (Math.min(before, after) >= .7f * flank) {
                    mask.set(y * width + left, y * width + right + 1);
                    if (Math.round(rule) == 0) lowestRule = y;
                    continue;
                }
            }
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) >= 155) continue;
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                b = Math.max(b, y);
            }
        }
        if (l <= left || r >= right || b >= bottom || r - l < .45f * gap || b - t < .78f * gap
                || b - t > 1.42f * gap || Math.abs((l + r) * .5 - head.x()) > .38f * gap) return null;
        int ocr = 0;
        for (var word : words) {
            if (word.text().length() != 1) continue;
            int digit = word.text().charAt(0) - '0';
            if (digit < 1 || digit > 4) continue;
            if (l < word.left() * width || r > word.right() * width
                    || t < word.top() * height - 1 || b > word.bottom() * height + 1) continue;
            if (ocr != 0 && ocr != digit) return null;
            ocr = digit;
        }
        var box = new WordDigit(l, t, r, b);
        if (ocr == 3 && lowestRule > t && lowestRule < b) {
            for (int yy = lowestRule - 2; yy <= lowestRule + 1; yy++)
                for (int xx = (l + r) / 2 - 2; xx <= (l + r) / 2 + 2; xx++)
                    if (FingeringAnnotationFilter.hasFingerThreeBowl(ink, width, height, xx, yy, gap))
                        return new DownstemDigit(3, box, true);
        }

        int digit = 0;
        float margin = ocr == 0 ? .08f : .055f;
        for (int ly = Math.max(top, t - 1); ly <= t + 1; ly++)
            for (int ry = b - 1; ry <= b + 1; ry++)
                for (int lx = Math.max(left + 1, l - 1); lx <= l + 1; lx++)
                    for (int rx = r - 1; rx <= Math.min(right - 1, r + 1); rx++) {
                        var fit = JoinedDigitTemplates.inspect(ink, width, height, mask, lx, ly, rx, ry, () -> {});
                        if (fit == null || fit.best() < .60f || fit.best() - fit.runner() < margin) continue;
                        int winner = 0;
                        for (int i = 1; i < fit.scores().length; i++)
                            if (fit.scores()[i] > fit.scores()[winner]) winner = i;
                        digit = winner;
                        margin = fit.best() - fit.runner();
                    }
        if (detached && ocr == 3 && digit != 3 && r - l >= .53f * gap) {
            for (int padding = 0; padding <= 1; padding++) {
                int dl = l - padding, dr = r + padding, dt = t - padding, db = b + padding;
                int gw = dr - dl + 1, gh = db - dt + 1;
                var fit = JoinedDigitTemplates.inspect(ink, width, height, mask, dl, dt, dr, db, () -> {});
                if (fit != null && fit.scores()[3] >= .63f && fit.best() - fit.scores()[3] <= .085f
                        && FingeringThreeInk.opening(ink, width, mask, dl, dt, gw, gh, .17f, .42f)
                        && FingeringThreeInk.opening(ink, width, mask, dl, dt, gw, gh, .54f, .77f)) {
                    digit = 3;
                    break;
                }
            }
        }
        return digit >= 1 && digit <= 4 && (ocr == 0 || digit == ocr)
                ? new DownstemDigit(digit, box, ocr != 0) : null;
    }


    private static int lastPrintedRule(byte[] ink, int width, int height, int left, int right,
            float floor, float gap) {
        int flank = Math.round(gap * .68f), aim = Math.round(floor), reach = Math.round(gap * .54f);
        if (left - flank < 0 || right + flank >= width || aim - reach < 0 || aim + reach >= height)
            return -1;
        int best = -1;
        for (int y = aim - reach; y <= aim + reach; y++) {
            int row = y * width, a = 0, b = 0, middle = 0;
            for (int d = 1; d <= flank; d++) {
                if ((ink[row + left - d] & 255) < 195) a++;
                if ((ink[row + right + d] & 255) < 195) b++;
            }
            for (int x = left; x <= right; x++) if ((ink[row + x] & 255) < 195) middle++;
            if (Math.min(a, b) >= flank * .77f && middle >= (right - left + 1) * .75f) best = y;
        }
        return best;
    }

    /** Detached below-staff digits on a complete descending downstem dotted-sixteenth lane. */
    private static void includeDescendingDottedSixteenthFingerings(List<Mark> marks, List<Head> lane,
            List<PlayingTechniqueDetector.Word> words, byte[] raw, byte[] normal, int width, int height) {
        var glyphs = new ArrayList<DetachedLowerDigit>(lane.size());
        for (var head : lane) {
            var a = detachedLowerDottedDigit(raw, width, height, head);
            var b = detachedLowerDottedDigit(normal, width, height, head);
            if (a == null || b == null || !a.agrees(b)) return;
            glyphs.add(new DetachedLowerDigit(a, b));
        }
        var anchored = new int[lane.size()];
        for (var word : words) {
            var token = word.text().replace(" ", "");
            if (!token.matches("[1-4]+")) continue;
            var covered = new ArrayList<Integer>();
            for (int i = 0; i < glyphs.size(); i++) {
                var a = glyphs.get(i).raw();
                if (a.left() >= word.left() * width - 1 && a.right() <= word.right() * width + 1
                        && a.top() >= word.top() * height - 1 && a.bottom() <= word.bottom() * height + 1)
                    covered.add(i);
            }
            if (covered.size() != token.length()) continue;
            for (int i = 0; i < covered.size(); i++) {
                int owner = covered.get(i);
                var glyph = glyphs.get(owner);
                int digit = token.charAt(i) - '0';
                if (!matchesWordDigit(raw, width, height, glyph.raw(), digit)
                        || !matchesWordDigit(normal, width, height, glyph.normal(), digit)) continue;
                if (anchored[owner] != 0 && anchored[owner] != digit) return;
                anchored[owner] = digit;
            }
        }
        if (java.util.Arrays.stream(anchored).filter(n -> n > 0).count() < 2) return;
        var additions = new ArrayList<Mark>();
        for (int i = 0; i < lane.size(); i++) {
            int digit = anchored[i];
            if (digit == 0) {
                var head = lane.get(i);
                var a = digitBelowDownstem(raw, width, height, head, List.of());
                var b = digitBelowDownstem(normal, width, height, head, List.of());
                if (a != null && b != null && a.digit() == b.digit() && a.box().agrees(b.box())
                        && a.box().agrees(glyphs.get(i).raw())) digit = a.digit();
                else digit = matchingDetachedDigit(glyphs, anchored, i, raw, normal, width, height);
            }
            if (digit == 0) return;
            var mark = new Mark(lane.get(i).index(), digit, Placement.BELOW);
            if (marks.stream().noneMatch(old -> old.noteIndex() == mark.noteIndex()
                    && old.placement() == Placement.BELOW)) additions.add(mark);
        }
        marks.addAll(additions);
    }

    private record DetachedLowerDigit(WordDigit raw, WordDigit normal) {}

    private static WordDigit detachedLowerDottedDigit(byte[] ink, int width, int height, Head head) {
        float gap = (float) (head.gap() * 8 / 8.2);
        if (gap < 10 || gap > 25) return null;
        float floor = (float) (head.y() + head.note().staffStep() * gap * .5);
        var stem = PairedTremoloInk.stem(ink, width, height, head.x(), head.y(), gap, -1);
        if (stem == null) return null;
        int left = (int) Math.round(head.x() - .87 * gap), right = (int) Math.round(head.x() + .87 * gap);
        int top = Math.max(Math.round(stem.endY() + .23f * gap), Math.round(floor - .35f * gap));
        int bottom = Math.round(floor + 2.40f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height || top >= bottom) return null;
        var boxes = detachedLowerWordDigits(ink, width, height, left, top, right, bottom, floor, gap);
        if (boxes.size() != 1) return null;
        var box = boxes.get(0);
        return Math.abs(box.x() - head.x()) <= .36f * gap
                && box.bottom() - box.top() >= .78f * gap && box.bottom() - box.top() <= 1.42f * gap ? box : null;
    }

    /** Ignore only a bilateral lowest staff stripe in a bounded detached-digit window. */
    private static List<WordDigit> detachedLowerWordDigits(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, float floor, float gap) {
        int flank = Math.round(.54f * gap), w = right - left + 1, h = bottom - top + 1;
        if (left < flank || right + flank >= width) return List.of();
        var local = new byte[w * h];
        int lastRule = -1;
        for (int y = top; y <= bottom; y++) {
            boolean stripe = false;
            if (Math.abs(y - floor) < .35f * gap) {
                int before = 0, after = 0;
                for (int dx = 1; dx <= flank; dx++) {
                    if ((ink[y * width + left - dx] & 255) < 195) before++;
                    if ((ink[y * width + right + dx] & 255) < 195) after++;
                }
                stripe = Math.min(before, after) >= .70f * flank;
            }
            int offset = (y - top) * w;
            if (stripe) {
                java.util.Arrays.fill(local, offset, offset + w, (byte) 255);
                lastRule = y;
            } else System.arraycopy(ink, y * width + left, local, offset, w);
        }
        final int rule = lastRule;
        return wordDigits(local, w, h, 0, 0, w - 1, h - 1).stream()
                .map(box -> new WordDigit(box.left() + left, box.top() + top,
                        box.right() + left, box.bottom() + top))
                .filter(box -> box.top() > rule)
                .toList();
    }

    private static int matchingDetachedDigit(List<DetachedLowerDigit> glyphs, int[] anchored, int index,
            byte[] raw, byte[] normal, int width, int height) {
        var glyph = glyphs.get(index);
        var a = detachedFingerInk(raw, width, glyph.raw());
        var b = detachedFingerInk(normal, width, glyph.normal());
        int result = 0;
        for (int i = 0; i < glyphs.size(); i++) {
            int digit = anchored[i];
            if (digit == 0) continue;
            var reference = glyphs.get(i);
            if (!a.matches(detachedFingerInk(raw, width, reference.raw()))
                    || !b.matches(detachedFingerInk(normal, width, reference.normal()))) continue;
            if (result != 0 && result != digit) return 0;
            result = digit;
        }
        return result;
    }

    private static RuledFingerInk detachedFingerInk(byte[] ink, int width, WordDigit box) {
        return ruledFingerInk(ink, width, new BitSet(), box.left(), box.top(), box.right(), box.bottom());
    }

    private static boolean descendingDottedSixteenths(List<Head> lane) {
        int previous = Integer.MAX_VALUE;
        for (int i = 0; i < lane.size(); i++) {
            var h = lane.get(i);
            var n = h.note();
            boolean dotted = i % 2 == 0;
            if (!PrintedFingeringDigits.ordinaryAttack(h) || n.stemDirection() != -1 || n.staffStep() > previous
                    || n.staffStep() < 7 || n.tupletDivisor() != 1 || n.unbeamedDurationBeats() != 0
                    || n.beamCount() != (dotted ? 2 : 3) || n.augmentationDots() != (dotted ? 1 : 0)) return false;
            if (i > 0 && (h.x() - lane.get(i - 1).x() < 1.4 * h.gap()
                    || h.x() - lane.get(i - 1).x() > 3.7 * h.gap())) return false;
            previous = n.staffStep();
        }
        return lane.get(0).note().staffStep() > previous;
    }

    /** Read detached fingerings after a beam direction change within the run. */
    private static void includeOpposedDottedSixteenthFingerings(List<Mark> marks, Set<Integer> occupied,
            List<Head> row, List<PlayingTechniqueDetector.Word> words,
            byte[] raw, byte[] normalized, int width, int height) {
        float gap = (float) (row.get(0).gap() * 8 / 8.2);
        if (gap < 10 || gap > 25) return;
        var terminal = row.get(row.size() - 1);
        float hint = (float) (terminal.y() + terminal.note().staffStep() * gap * .5f);
        var a = PrintedDirectionStaff.printedRules(raw, width, height, (float) terminal.x(), hint, gap);
        var b = PrintedDirectionStaff.printedRules(normalized, width, height, (float) terminal.x(), hint, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > 2) return;
        var picked = new ArrayList<Mark>();
        var held = new ArrayList<UnlabelledFinger>();
        var threes = new ArrayList<MatchedDetachedThreeShape.Reference>();
        int tokenCount = 0;
        for (var head : row) {
            var original = opposedFingeringComponent(raw, width, height, head, a[0], gap);
            var prepared = opposedFingeringComponent(normalized, width, height, head, b[0], gap);
            if (original == null || prepared == null || !original.agrees(prepared)) continue;
            int label = containedFingeringWord(words, original, width, height);
            if (label < 0) continue;
            int d0 = readOpposedFingering(raw, width, height, original, label);
            int d1 = readOpposedFingering(normalized, width, height, prepared, label);
            if (d0 == 0 || d1 != d0) {
                if (label == 0) held.add(new UnlabelledFinger(head.index(), original, prepared));
                continue;
            }
            if (label == d0) {
                tokenCount++;
                if (d0 == 3) threes.add(new MatchedDetachedThreeShape.Reference(
                        opposedFingerSamples(raw, width, original), opposedFingerSamples(normalized, width, prepared)));
            }
            if (!occupied.contains(head.index())) picked.add(new Mark(head.index(), d0, Placement.BELOW));
        }
        if (tokenCount < 3) return;
        for (var digit : held) {
            if (!occupied.contains(digit.owner())
                    && matchesOpposedDetachedThree(raw, width, digit.original(), threes, false)
                    && matchesOpposedDetachedThree(normalized, width, digit.prepared(), threes, true))
                picked.add(new Mark(digit.owner(), 3, Placement.BELOW));
        }
        marks.addAll(picked);
    }

    private record UnlabelledFinger(int owner, WordDigit original, WordDigit prepared) {}

    private static boolean opposedDottedFingeringOwners(List<Head> row) {
        int previous = Integer.MAX_VALUE, clef = row.get(0).note().clefBottomDiatonic();
        for (int i = 0; i < row.size(); i++) {
            var head = row.get(i);
            var note = head.note();
            if (!PrintedFingeringDigits.ordinaryAttack(head) || note.staffCount() != 1
                    || note.crossStaffBeam() || note.clefBottomDiatonic() != clef
                    || note.stemDirection() != (i < 8 ? -1 : 1) || note.staffStep() > previous
                    || note.tupletDivisor() != 1 || note.beamCount() < 2 || note.beamCount() > 3
                    || note.augmentationDots() > 1 || i % 2 == 0 && note.augmentationDots() != 1
                    || note.unbeamedDurationBeats() != 0) return false;
            if (i > 0 && (head.x() - row.get(i - 1).x() < 1.45 * head.gap()
                    || head.x() - row.get(i - 1).x() > 4.25 * head.gap())) return false;
            previous = note.staffStep();
        }
        return true;
    }

    private static WordDigit opposedFingeringComponent(byte[] raster, int width, int height, Head head,
            float floor, float gap) {
        boolean down = head.note().stemDirection() < 0;
        var stem = PairedTremoloInk.stem(raster, width, height, head.x(), head.y(), gap, head.note().stemDirection());
        if (stem == null) return null;
        int left = (int) Math.round(head.x() - .86 * gap), right = (int) Math.round(head.x() + .86 * gap);
        int top = down ? Math.round(stem.endY() + .08f * gap) : Math.round(floor + .16f * gap);
        int bottom = Math.round(floor + (down ? 4.05f : 2.25f) * gap);
        if (left < 2 || right >= width - 2 || top < 2 || bottom >= height - 2 || top >= bottom) return null;
        WordDigit result = null;
        for (var c : RawNumeralComponents.captureLongWindow(raster, width, height, left, top, right, bottom, 145).components()) {
            if (c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                    || c.size() < gap * gap * .15f || c.right - c.left < .38f * gap || c.right - c.left > 1.24f * gap
                    || c.bottom - c.top < .80f * gap || c.bottom - c.top > 1.42f * gap
                    || Math.abs((c.left + c.right) * .5 - head.x()) > .32 * gap) continue;
            if (result != null) return null;
            result = new WordDigit(c.left, c.top, c.right, c.bottom);
        }
        return result;
    }

    private static int containedFingeringWord(List<PlayingTechniqueDetector.Word> words, WordDigit box,
            int width, int height) {
        int digit = 0;
        for (var word : words) {
            if (word.text().length() != 1 || box.left() < word.left() * width - 1
                    || box.right() > word.right() * width + 1 || box.top() < word.top() * height - 1
                    || box.bottom() > word.bottom() * height + 1) continue;
            int found = word.text().charAt(0) - '0';
            if (found < 1 || found > 4) continue;
            if (digit != 0 && digit != found) return -1;
            digit = found;
        }
        return digit;
    }

    private static int readOpposedFingering(byte[] ink, int width, int height, WordDigit box, int label) {
        int digit = 0;
        float margin = label == 0 ? .08f : .055f;
        var masked = new BitSet();
        for (int l = box.left() - 1; l <= box.left() + 1; l++)
            for (int r = box.right() - 1; r <= box.right() + 1; r++)
                for (int t = box.top() - 1; t <= box.top() + 1; t++)
                    for (int b = box.bottom() - 1; b <= box.bottom() + 1; b++) {
                        var fit = JoinedDigitTemplates.inspect(ink, width, height, masked, l, t, r, b, () -> {});
                        if (fit == null) continue;
                        if (label == 3 && FingeringThreeInk.proves(ink, width, masked, l, t, r, b, fit))
                            return 3;
                        if (fit.best() < .60f || fit.best() - fit.runner() < margin) continue;
                        int winner = 0;
                        for (int i = 1; i < fit.scores().length; i++)
                            if (fit.scores()[i] > fit.scores()[winner]) winner = i;
                        if (winner < 1 || winner > 4 || label != 0 && label != winner) continue;
                        digit = winner;
                        margin = fit.best() - fit.runner();
                    }
        return digit;
    }

    private static List<float[]> opposedFingerSamples(byte[] ink, int width, WordDigit box) {
        var variants = new ArrayList<float[]>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                variants.add(MatchedDetachedThreeShape.vector(
                        ink, width, box.left() - dx, box.top() - dy, box.right() + dx, box.bottom() + dy));
        return variants;
    }

    private static boolean matchesOpposedDetachedThree(byte[] ink, int width, WordDigit box,
            List<MatchedDetachedThreeShape.Reference> references, boolean normalized) {
        if (references.size() < 2) return false;
        for (int l = box.left() - 1; l <= box.left() + 1; l++)
            for (int r = box.right() - 1; r <= box.right() + 1; r++)
                for (int t = box.top() - 1; t <= box.top() + 1; t++)
                    for (int b = box.bottom() - 1; b <= box.bottom() + 1; b++)
                        if (MatchedDetachedThreeShape.proves(ink, width, l, t, r, b, references, normalized)) return true;
        return false;
    }
}
