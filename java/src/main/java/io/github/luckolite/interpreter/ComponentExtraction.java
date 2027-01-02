// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class ComponentExtraction {
    private ComponentExtraction() {}

    static ExactComponentMembers.Budget componentAuthenticationBudget(long planeBytes) {
        return new ExactComponentMembers.Budget(2L * planeBytes + 4096, 4096);
    }

    static ExactComponentMembers.Budget componentMembershipBudget() {
        return new ExactComponentMembers.Budget(64_000_000, 128L * 1024 * 1024);
    }

    static Component componentSlice(
            byte[] labels, int width, Component source, int top, int bottom) {
        return componentSlice(labels, width, source, top, bottom, null);
    }

    static Component componentSlice(
            byte[] labels,
            int width,
            Component source,
            int top,
            int bottom,
            ExactComponentMembers.Split lineage) {
        return componentSlice(labels, width, source, top, bottom, lineage, false);
    }

    static Component componentSlice(
            byte[] labels,
            int width,
            Component source,
            int top,
            int bottom,
            ExactComponentMembers.Split lineage,
            boolean optionalCapture) {
        return componentSlice(labels, width, source, top, bottom, lineage, optionalCapture,
                OmrMeasurePostProcessor.NOTEHEAD);
    }

    static Component componentSlice(
            byte[] labels,
            int width,
            Component source,
            int top,
            int bottom,
            ExactComponentMembers.Split lineage,
            boolean optionalCapture, byte label) {
        var members = lineage == null ? null : lineage.beginChild();
        int area = 0, minX = source.maxX() + 1, maxX = source.minX() - 1;
        int minY = bottom + 1, maxY = top - 1;
        long sumX = 0, sumY = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = source.minX(); x <= source.maxX(); x++) {
                if (labels[y * width + x] != label) continue;
                if (members != null) members.add(y, x, x);
                area++;
                sumX += x;
                sumY += y;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        Component sliced =
                area < 3
                        ? null
                        : new Component(
                                area,
                                minX,
                                maxX,
                                minY,
                                maxY,
                                sumX / (float) area,
                                sumY / (float) area);
        if (lineage != null && sliced != null) {
            var stats =
                    new ExactComponentMembers.Stats(
                            area, minX, maxX, minY, maxY, sumX / (float) area, sumY / (float) area);
            if (optionalCapture) lineage.captureIfExact(sliced, stats, members);
            else lineage.capture(sliced, stats, members);
        }
        return sliced;
    }

    static List<Component> findComponents(
            byte[] labels, int width, int height, byte target) {
        return findComponents(labels, width, height, target, null, null);
    }

    private static List<Component> findComponents(
            byte[] labels,
            int width,
            int height,
            byte target,
            byte[] rawGray,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins) {
        return findComponents(labels, width, height, target, rawGray, origins, null);
    }

    static List<Component> findComponents(
            byte[] labels,
            int width,
            int height,
            byte target,
            byte[] rawGray,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins,
            ExactComponentMembers.Collector membership) {
        return findComponents(labels, width, height, target, rawGray, origins, membership, null);
    }

    static List<Component> findComponents(
            byte[] labels, int width, int height, byte target, byte[] rawGray,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins,
            ExactComponentMembers.Collector membership, DecodePreview preview) {
        // Keep the prior behavior for non-raster arguments, including partial rows.
        if (width <= 0 || height <= 0 || (long) width * height != labels.length)
            return findComponentsByPixel(labels, width, height, target);
        if (membership != null && !membership.bindInput(labels, rawGray, width, height))
            membership = null;
        List<Component> result = new ArrayList<>();
        var remaining = PackedGrayInk.matchingLabels(labels, target);
        if (remaining == null) return result;
        int[] stack = new int[Math.min(labels.length, 256)];
        for (int origin = remaining.nextInk(0, labels.length); origin < labels.length;
                origin = remaining.nextInk(origin + 1, labels.length)) {
            int stackSize = 0;
            stack[stackSize++] = origin;
            remaining.remove(origin);
            int area = 0, minX = width, minY = height, maxX = 0, maxY = 0;
            long sumX = 0, sumY = 0;
            List<int[]> acceptedRuns = origins == null ? null : new ArrayList<>();
            var memberRuns = membership == null ? null : membership.begin();
            while (stackSize > 0) {
                int current = stack[--stackSize];
                int y = current / width, row = y * width, x = current - row;
                int left = remaining.runStart(current, row) - row;
                int end = remaining.nextGap(current + 1, row + width);
                int right = end - row - 1;
                remaining.removeRun(row + left, end - 1);
                int count = right - left + 1;
                if (acceptedRuns != null) acceptedRuns.add(new int[] {y, left, right});
                if (memberRuns != null) memberRuns.add(y, left, right);
                area += count;
                sumX += ((long) left + right) * count / 2;
                sumY += (long) y * count;
                minX = Math.min(minX, left);
                maxX = Math.max(maxX, right);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                int first = Math.max(0, left - 1), last = Math.min(width - 1, right + 1);
                for (int dy = -1; dy <= 1; dy += 2) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= height) continue;
                    int nextRow = ny * width;
                    int neighborEnd = nextRow + last + 1;
                    for (int next = remaining.nextInk(nextRow + first, neighborEnd); next < neighborEnd;) {
                        remaining.remove(next);
                        if (stackSize == stack.length) {
                            int capacity;
                            if (stack.length < 65536)
                                capacity = (int) Math.min(labels.length, stack.length * 2L);
                            else {
                                // Each target pixel supplies at most one queued seed.
                                capacity = 0;
                                for (byte label : labels) if (label == target) capacity++;
                            }
                            stack = java.util.Arrays.copyOf(stack, capacity);
                        }
                        stack[stackSize++] = next;
                        // One queued seed covers this as-yet-unvisited horizontal run.
                        int stop = remaining.nextGap(next + 1, neighborEnd);
                        if (stop == neighborEnd) break;
                        next = remaining.nextInk(stop + 1, neighborEnd);
                    }
                }
            }
            if (area >= 3) {
                Component accepted =
                        new Component(
                                area,
                                minX,
                                maxX,
                                minY,
                                maxY,
                                sumX / (float) area,
                                sumY / (float) area);
                result.add(accepted);
                if (preview != null) preview.notehead(minX, minY, maxX + 1, maxY + 1);
                if (membership != null)
                    membership.record(
                            accepted,
                            new ExactComponentMembers.Stats(
                                    area,
                                    minX,
                                    maxX,
                                    minY,
                                    maxY,
                                    sumX / (float) area,
                                    sumY / (float) area),
                            target,
                            memberRuns);
                if (origins != null) {
                    var acceptedOrigin =
                            RestFigureOrigins.HeadOrigin.accepted(
                                    accepted, rawGray, width, height, acceptedRuns);
                    if (acceptedOrigin != null) origins.put(accepted, acceptedOrigin);
                }
            }
        }
        return result;
    }

    private static List<Component> findComponentsByPixel(
            byte[] labels, int width, int height, byte target) {
        boolean[] visited = new boolean[labels.length];
        int[] stack = new int[labels.length];
        List<Component> result = new ArrayList<>();
        for (int origin = 0; origin < labels.length; origin++) {
            if (visited[origin] || labels[origin] != target) continue;
            int stackSize = 0;
            stack[stackSize++] = origin;
            visited[origin] = true;
            int area = 0, minX = width, minY = height, maxX = 0, maxY = 0;
            long sumX = 0, sumY = 0;
            while (stackSize > 0) {
                int current = stack[--stackSize];
                int x = current % width, y = current / width;
                area++;
                sumX += x;
                sumY += y;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                        int next = ny * width + nx;
                        if (!visited[next] && labels[next] == target) {
                            visited[next] = true;
                            stack[stackSize++] = next;
                        }
                    }
            }
            if (area >= 3)
                result.add(
                        new Component(
                                area,
                                minX,
                                maxX,
                                minY,
                                maxY,
                                sumX / (float) area,
                                sumY / (float) area));
        }
        return result;
    }
}
