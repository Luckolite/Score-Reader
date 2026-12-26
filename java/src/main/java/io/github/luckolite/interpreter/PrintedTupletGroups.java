// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.luckolite.interpreter.RawNumeralComponents.Component;

/** Read the two hooks as a single span, including rests and unequal subdivisions. */
final class PrintedTupletGroups {
    private PrintedTupletGroups() {}

    static List<ScoreNoteEvent> recover(List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            int realCount, byte[] ink, int width, int height) {
        if (ink == null || ink.length != (long) width * height || notes.size() < 2) return notes;
        var lanes = new ArrayList<List<Integer>>(bars.size());
        for (int m = 0; m < bars.size(); m++) lanes.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < bars.size() && n.staffCount() == 1
                    && (n.articulations() & NoteOrnament.GRACE) == 0)
                lanes.get(n.measureIndex()).add(i);
        }
        var result = new ArrayList<>(notes);
        for (int m = 0; m < bars.size(); m++) {
            var lane = lanes.get(m);
            if (lane.size() < 2 || lane.size() > 64) continue;
            lane.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bar = bars.get(m);
            float gap = (bar.bottom() - bar.top()) * height / 8;
            if (gap < 6 || gap > 40) continue;
            var page = new Window(ink, width, height, gap, bar);
            if (lane.size() == 7 && lane.stream().allMatch(i -> i < realCount
                    && notes.get(i).beamCount() == 1 && notes.get(i).augmentationDots() == 1
                    && notes.get(i).tupletDivisor() == 1)
                    && page.seven(notes.get(lane.get(3)))) {
                for (int i : lane) result.set(i, notes.get(i).withTupletRatio(7, 4));
                continue;
            }
            List<Component> shapes = null;
            int brackets = 0;
            for (int start = 0; start < lane.size() - 1; start++) {
                for (int count = 4; count >= 2; count--) {
                    if (start + count > lane.size()) continue;
                    var group = lane.subList(start, start + count);
                    if (!eligible(group, notes, realCount)) continue;
                    var a = notes.get(group.get(0));
                    var b = notes.get(group.get(count - 1));
                    if (shapes == null) shapes = page.aboveStaff(lane, notes, realCount);
                    if (!page.bracket(shapes, page.x(a), page.x(b))
                            && !(count == 3 && a.beamCount() == 2 && start > 0 && start + 3 < lane.size()
                            && notes.get(lane.get(start - 1)).beamCount() == 1
                            && notes.get(lane.get(start + 3)).beamCount() == 1
                            && page.slurredGroup(a, notes.get(group.get(1)), b, shapes))) continue;
                    for (int i : group) {
                        var n = notes.get(i);
                        if (n.augmentationDots() == 1) n = n.withBeamDotsAndStem(n.beamCount(), 0, n.stemDirection());
                        result.set(i, n.withTupletRatio(3, 2));
                    }
                    brackets++;
                    start += count - 1;
                    break;
                }
            }
            // Repeated mixed groups may omit the arms over a note and its following rest.
            if (brackets >= 2 && realCount < notes.size()) {
                for (int j = 1; j < lane.size(); j++) {
                    int attack = lane.get(j - 1), rest = lane.get(j);
                    if (attack >= realCount || rest < realCount) continue;
                    var a = result.get(attack);
                    var b = result.get(rest);
                    if (a.tupletDivisor() != 1 || b.tupletDivisor() != 1
                            || a.augmentationDots() != 0 || a.beamCount() + 1 != b.beamCount()
                            || !eligible(lane.subList(j - 1, j + 1), result, realCount)
                            || !page.centeredThree(shapes, page.x(a), page.x(b))) continue;
                    result.set(attack, a.withTupletRatio(3, 2));
                    result.set(rest, b.withTupletRatio(3, 2));
                }
            }
        }
        return result.equals(notes) ? notes : List.copyOf(result);
    }

    private static boolean eligible(List<Integer> group, List<ScoreNoteEvent> notes, int realCount) {
        int units = 0;
        boolean unchanged = true;
        float previous = -1;
        for (int i : group) {
            var n = notes.get(i);
            if (n.positionInMeasure() - previous < .018f || n.beamCount() > 2
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1
                    || n.tupletDivisor() != 1 && n.tupletDivisor() != 3
                    || n.augmentationDots() != 0 && !(group.size() == 2 && i < realCount
                            && n.augmentationDots() == 1 && n.beamCount() == 1)) return false;
            previous = n.positionInMeasure();
            unchanged &= n.tupletDivisor() == 3;
            units += 4 >> n.beamCount();
        }
        if (unchanged) return false;
        return switch (group.size()) {
            case 2 -> units == 3 || units == 6;
            case 3 -> units == 3 || units == 12;
            case 4 -> units == 12;
            default -> false;
        };
    }

    private record Window(byte[] ink, int width, int height, float gap, MeasureRegion bar) {
        float x(ScoreNoteEvent n) {
            return (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
        }

        List<Component> aboveStaff(List<Integer> lane, List<ScoreNoteEvent> notes, int realCount) {
            for (int i : lane) {
                if (i >= realCount) continue;
                var n = notes.get(i);
                float upper = n.pageY() * height + gap * (n.staffStep() * .5f - 4);
                return shapes(bar.left() * width - gap, upper - 5 * gap, bar.right() * width + gap, upper + .45f * gap);
            }
            return List.of();
        }

        List<Component> shapes(float left, float top, float right, float bottom) {
            int x0 = Math.max(0, Math.round(left)), x1 = Math.min(width - 1, Math.round(right));
            int y0 = Math.max(0, Math.round(top)), y1 = Math.min(height - 1, Math.round(bottom));
            if (x0 >= x1 || y0 >= y1 || (long) (x1-x0+1) * (y1-y0+1) > 500_000) return List.of();
            return RawNumeralComponents.captureLongWindow(ink, width, height, x0, y0, x1, y1, 185).components();
        }

        boolean seven(ScoreNoteEvent mid) {
            float cx = x(mid), cy = mid.pageY() * height;
            for (var c : shapes(cx - gap * 1.6f, cy + gap, cx + gap * 1.6f, cy + 7 * gap)) {
                int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
                if (h >= gap * .8f && h <= gap * 1.7f && w >= .5f * h && w <= 1.1f * h
                        && Math.abs((c.left + c.right) * .5f - cx) < gap
                        && TupletNumeralShapes.looksLikeSeven(ink, width, c.left, c.top, w, h)) return true;
            }
            return false;
        }

        // A slur can join the digit to the right arm. Require the full secondary beam
        // and both angled rails, including the terminating hook beyond the slur.
        boolean slurredGroup(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent c, List<Component> shapes) {
            float x1 = x(a), x2 = x(b), x3 = x(c);
            if (a.stemDirection() != -1 || b.stemDirection() != -1 || c.stemDirection() != -1
                    || Math.abs((x1 + x3) * .5f - x2) > gap * .25f
                    || x3 - x1 < gap * 3 || x3 - x1 > gap * 7) return false;
            for (var arm : shapes) {
                if (Math.abs(arm.left - x1 + gap * .5f) > gap * .4f
                        || Math.abs(arm.right - x2 + gap) > gap * .5f || !arm(arm, true)) continue;
                for (int end = Math.round(x3 + gap * .22f); end <= x3 + gap * .95f; end++) {
                    for (int rise = Math.round(gap); rise <= gap * 2.5f; rise++) {
                        if (!slopedHooks(arm.left, arm.top, end, rise, x2)) continue;
                        if (PrintedTupletBeamOwner.connectedHeads(ink, width, height, x1, a.pageY() * height,
                                x3, c.pageY() * height, gap, -1)) return true;
                    }
                }
            }
            return false;
        }

        private boolean slopedHooks(int start, int y, int end, int rise, float center) {
            if (start < 1 || end >= width - 1 || y < 1 || y + rise + gap >= height) return false;
            int coverage = 0;
            for (int row = y + rise; row < y + rise + gap * .8f; row++)
                if (dark(end, row)) coverage++;
            if (coverage < gap * .65f) return false;
            int crossed = 0;
            for (int x = start; x <= end; x++) {
                int row = y + Math.round((x - start) * rise / (float)(end - start));
                if (Math.abs(x - center) <= gap * 1.08f) {
                    if (dark(x, y + Math.round(rise * .5f - gap * .18f))) crossed++;
                } else if (!dark(x, row - 1) && !dark(x, row) && !dark(x, row + 1)) return false;
            }
            return crossed >= gap * .18f;
        }

        private boolean dark(int x, int y) {
            return y >= 0 && (ink[y * width + x] & 255) < 196;
        }

        boolean centeredThree(List<Component> shapes, float left, float right) {
            if (right - left < 1.65f * gap || right - left > 4.5f * gap) return false;
            for (var digit : shapes) {
                if (digit.bottom - digit.top < gap * .7f || digit.bottom - digit.top > gap * 1.65f
                        || Math.abs(digit.left + digit.right - left - right) > gap * .44f) continue;
                if (TripletRhythmDetector.isIsolatedThree(digit, width)) return true;
            }
            return false;
        }

        boolean bracket(List<Component> shapes, float left, float right) {
            float span = right - left;
            if (span < 1.5f * gap || span > 24 * gap) return false;
            for (var a : shapes) {
                if (Math.abs(a.left - left + gap * .5f) > gap * .78f || !arm(a, true)) continue;
                for (var b : shapes) {
                    if (Math.abs(b.right - right - gap * .5f) > gap * .84f
                            || b.left - a.right < gap || b.left - a.right > 2.45f * gap
                            || Math.abs(b.top - a.top) > gap * 1.6f || !arm(b, false)) continue;
                    for (var digit : shapes) {
                        if (digit.left <= a.right || digit.right >= b.left
                                || digit.bottom - digit.top < gap * .7f || digit.bottom - digit.top > gap * 1.65f
                                || Math.abs(digit.top + digit.bottom - a.top - b.top) > gap * 1.2f) continue;
                        if (TripletRhythmDetector.isIsolatedThree(digit, width)
                                && !TupletNumeralNeighbors.joinedText(ink, width, height,
                                        digit.left, digit.top, digit.right, digit.bottom)) return true;
                    }
                }
            }
            return false;
        }

        boolean arm(Component c, boolean left) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (w < gap * .38f || h < gap * .48f || h > gap * 1.8f) return false;
            int bottom = c.top, top = c.bottom;
            for (int i = 0; i < c.size(); i++) {
                int x = c.pixel(i) % width, y = c.pixel(i) / width;
                if ((left ? x - c.left : c.right - x) <= gap * .16f) {
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
            }
            return bottom - top >= gap * .43f;
        }
    }
}
