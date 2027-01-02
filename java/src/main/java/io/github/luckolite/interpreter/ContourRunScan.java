// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.PrintedContourGeometry.appendRaw;
import static io.github.luckolite.interpreter.PrintedContourGeometry.bridgeRule;
import static io.github.luckolite.interpreter.PrintedContourGeometry.link;
import static io.github.luckolite.interpreter.PrintedContourGeometry.thinAcross;

import io.github.luckolite.interpreter.PrintedContourGeometry.Run;
import io.github.luckolite.interpreter.PrintedContourGeometry.StaffRuleWitness;
import io.github.luckolite.interpreter.PrintedSlurContours.HeadEvidence;
import io.github.luckolite.interpreter.PrintedSlurContours.RawBand;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Connect vertical ink runs in one staff window. Each detector supplies its own rail test. */
final class ContourRunScan {
    static final int MAX_RUNS = 200_000;

    private final byte[] gray, labels;
    private final int width, height;
    private final StaffPitchTrack track;
    private final HeadEvidence heads;
    private final float[] bottoms, gaps;
    private final StaffRuleWitness ruleWitness;
    private final boolean retainRaw;

    final ArrayList<Run> runs = new ArrayList<>();
    int[] parents = new int[8192];
    private List<Integer> current;
    private List<Integer> previous = List.of(), beforePrevious = List.of(), threeBack = List.of(),
            fourBack = List.of(), fiveBack = List.of(), sixBack = List.of();

    ContourRunScan(byte[] gray, byte[] labels, int width, int height, StaffPitchTrack track,
            HeadEvidence heads, float[] bottoms, float[] gaps, StaffRuleWitness ruleWitness,
            boolean retainRaw) {
        this.gray = gray;
        this.labels = labels;
        this.width = width;
        this.height = height;
        this.track = track;
        this.heads = heads;
        this.bottoms = bottoms;
        this.gaps = gaps;
        this.ruleWitness = ruleWitness;
        this.retainRaw = retainRaw;
    }

    void startColumn() {
        current = new ArrayList<>();
    }

    /** Return false at the work limit, even if this run could merge with a previous one. */
    boolean append(int x, int first, int last, int maxThickness) {
        float base = bottoms[x], gap = gaps[x];
        if (runs.size() == MAX_RUNS) return false;
        if (runs.size() == parents.length)
            parents = Arrays.copyOf(parents, Math.min(MAX_RUNS, parents.length * 2));
        float center = (first + last) * .5f;
        // Removing a rail can split one physical stroke into two runs in the same
        // column. Rejoin only a continuous thin raw stroke across that actual rail.
        if (!current.isEmpty()) {
            int priorId = current.get(current.size() - 1);
            Run prior = runs.get(priorId);
            int priorTop = Math.round(base + prior.upper() * gap);
            int priorBottom = Math.round(base + prior.lower() * gap);
            boolean continuous = first - priorBottom <= maxThickness + 1;
            boolean rail = false;
            for (int yy = priorBottom + 1; yy < first && continuous; yy++) {
                if ((gray[yy * width + x] & 255) > 205
                        || heads != null && heads.contains(x, yy)
                        || labels != null
                                && (labels[yy * width + x]
                                                == OmrMeasurePostProcessor.NOTEHEAD
                                        || labels[yy * width + x]
                                                == OmrMeasurePostProcessor.CLEF_OR_KEY))
                    continuous = false;
                for (int rule = 0; rule < 5; rule++)
                    if (Math.abs(yy - (base - rule * gap)) <= Math.max(2, gap * .3f)
                            && ruleWitness.follows(x, yy, rule))
                        rail = true;
            }
            int thickness = last - priorTop + 1;
            if (continuous
                    && rail
                    && (thickness <= maxThickness
                            || thickness <= gap * 1.4f
                                    && thinAcross(
                                            gray,
                                            width,
                                            height,
                                            x,
                                            (priorTop + last) / 2,
                                            maxThickness))) {
                center = (priorTop + last) * .5f;
                runs.set(
                        priorId,
                        new Run(
                                x,
                                center,
                                (center - base) / gap,
                                gap,
                                prior.upper(),
                                (last - base) / gap,
                                !retainRaw
                                        ? List.of()
                                        : appendRaw(prior.members(), first, last)));
                link(priorId, previous, runs, parents, 1, height, bottoms, gaps, ruleWitness);
                return true;
            }
        }
        int id = runs.size();
        parents[id] = id;
        runs.add(
                new Run(
                        x,
                        center,
                        (center - base) / gap,
                        gap,
                        (first - base) / gap,
                        (last - base) / gap,
                        !retainRaw ? List.of() : List.of(new RawBand(first, last))));
        current.add(id);
        boolean connected =
                link(id, previous, runs, parents, 1, height, bottoms, gaps, ruleWitness);
        // A single missing raster column can bridge a thin contour; longer gaps cannot.
        if (!connected)
            connected =
                    link(id, beforePrevious, runs, parents, 2, height, bottoms, gaps, ruleWitness);
        if (!connected) {
            if (!bridgeRule(id, threeBack, runs, parents, gray, labels, width, track)
                    && !bridgeRule(id, fourBack, runs, parents, gray, labels, width, track)
                    && !bridgeRule(id, fiveBack, runs, parents, gray, labels, width, track))
                bridgeRule(id, sixBack, runs, parents, gray, labels, width, track);
        }
        return true;
    }

    void finishColumn() {
        sixBack = fiveBack;
        fiveBack = fourBack;
        fourBack = threeBack;
        threeBack = beforePrevious;
        beforePrevious = previous;
        previous = current;
    }
}
