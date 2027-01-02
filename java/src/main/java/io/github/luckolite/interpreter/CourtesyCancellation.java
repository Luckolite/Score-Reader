// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalRailEvidence.rawNaturalAtSeed;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.OmrScoreInterpreter.NaturalCancellation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class CourtesyCancellation {
    private CourtesyCancellation() {}

    /** Evaluate once at the actual onset; unknown/zero prior never spends NEW raw work. */
    static List<KeyVote> courtesyVotesAt(
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<CourtesyEnding> endings,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            int onset,
            Integer prior,
            RawCourtesyBudget rawCourtesy) {
        var result = new ArrayList<KeyVote>();
        KeyVote paddedCopy = null;
        float firstX = 0, lastX = 0;
        if (prior == null || prior == 0) rawCourtesy = null;
        for (CourtesyEnding ending : endings) {
            if (ending.lastMeasure() + 1 != onset) continue;
            Staff staff = ending.staff();
            float gap = staff.gap, boundary = ending.boundary() * width;
            int rail = SignatureCancellationInk.doubleBarRightRail(labels, gray, width, height, boundary, staff);
            if (rail < 0) {
                boundary =
                        provedNaturalCourtesyBoundary(
                                labels,
                                gray,
                                width,
                                height,
                                boundary,
                                staff,
                                candidates,
                                rawCourtesy);
                if (!Float.isFinite(boundary)) continue;
            }
            var glyphs = new ArrayList<SignatureGlyph>();
            var naturalSeeds = new java.util.IdentityHashMap<SignatureGlyph, AccidentalCandidate>();
            var naturalBodies =
                    new java.util.IdentityHashMap<SignatureGlyph, CourtesyNaturalBody>();
            for (var candidate : candidates) {
                var c = candidate.component();
                CourtesyNaturalBody naturalBody = null;
                if (c.centerX() < boundary + gap * .1f
                        || c.centerX() > boundary + gap * 8
                        || c.centerY() < staff.top - gap * 2
                        || c.centerY() > staff.bottom + gap * 2
                        || c.maxX() - c.minX() < gap * .35f
                        || c.maxX() - c.minX() > gap * 1.6f) continue;
                float sx = EnsembleKeySignatures.printedSignatureSharpCenter(gray, width, height, candidate, gap);
                int accidental = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                float y = Float.NaN;
                if (AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)) {
                    sx = c.centerX();
                    accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                } else if (Float.isFinite(sx)) {
                    accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                    y = EnsembleKeySignatures.printedSignatureSharp(gray, width, height, candidate, gap, true);
                } else {
                    sx = c.centerX();
                    if (PrintedFlatGlyph.matches(
                            gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), gap)) {
                        accidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
                        y = AccidentalPitchCenters.flatPitchCenter(labels, width, candidate, gap);
                    } else {
                        // The right crop boundary replaces the absent following note; the
                        // complete asymmetric natural still has to be proved in raw pixels.
                        int x = Math.round(c.maxX() + gap), cy = Math.round(c.centerY());
                        Component cropBoundary = new Component(1, x, x, cy, cy, x, c.centerY());
                        if (AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)
                                || rawNaturalAtSeed(gray, width, height, c, cropBoundary, gap))
                            accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                    }
                }
                if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                    y = AccidentalPitchCenters.naturalGlyphPitch(labels, width, height, candidate, gap);
                    if (!Float.isFinite(y)) {
                        CourtesyNaturalBody body =
                                rawCourtesyNaturalBody(gray, width, height, c, gap, rawCourtesy);
                        if (body != null) {
                            y = body.pitchY();
                            naturalBody = body;
                        }
                    }
                }
                if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
                if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                    boolean owned = false;
                    for (var existing : glyphs) {
                        CourtesyNaturalBody priorBody = naturalBodies.get(existing);
                        if (priorBody != null
                                && priorBody.ownsSeed(candidate, labels, width, rawCourtesy)) {
                            owned = true;
                            break;
                        }
                    }
                    if (owned) continue;
                    if (naturalBody != null)
                        for (var iterator = glyphs.iterator(); iterator.hasNext(); ) {
                            SignatureGlyph previous = iterator.next();
                            AccidentalCandidate seed = naturalSeeds.get(previous);
                            if (seed != null
                                    && naturalBody.ownsSeed(seed, labels, width, rawCourtesy)) {
                                iterator.remove();
                                naturalSeeds.remove(previous);
                                naturalBodies.remove(previous);
                            }
                        }
                    SignatureGlyph natural =
                            new SignatureGlyph(
                                    sx,
                                    accidental,
                                    y,
                                    naturalBody == null ? null : naturalBody.component());
                    glyphs.add(natural);
                    naturalSeeds.put(natural, candidate);
                    if (naturalBody != null) naturalBodies.put(natural, naturalBody);
                } else {
                    boolean duplicate = false;
                    for (var existing : glyphs)
                        if (Math.abs(existing.x() - sx) < gap * .5f) duplicate = true;
                    if (!duplicate) glyphs.add(new SignatureGlyph(sx, accidental, y));
                }
            }
            glyphs.sort(Comparator.comparingDouble(SignatureGlyph::x));
            if (glyphs.isEmpty() && prior != null && Math.abs(prior) == 1 && staff.count == 1 && rail >= 0) {
                var optical = CourtesyCancellationClosing.atEnding(labels, gray, source, width, height,
                        boundary, staff.bottom, gap);
                if (optical != null) {
                    var natural = new SignatureGlyph(optical.x(), ScoreNoteEvent.ACCIDENTAL_NATURAL,
                            optical.pitchY(), null);
                    var proof = cancellationEvidence(labels, gray, width, height,
                            List.of(natural), staff, candidates, optical);
                    if (proof.cancels(prior)) {
                        result.add(KeyVote.cancellation(proof));
                        continue;
                    }
                }
            }
            if (glyphs.isEmpty() || glyphs.size() > 7) continue;
            // A padded measure can stop before the double bar. Only a complete
            // cancellation on both printed staves may use its outer rail.
            float x = glyphs.get(0).x();
            boolean padded = x - boundary > gap * 2;
            if (padded && (prior == null || glyphs.size() < 2 || glyphs.size() != Math.abs(prior)
                    || glyphs.get(0).accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || staff.count != 2 || rail < 0 || x - rail > gap * 2)) continue;
            int family = glyphs.get(0).accidental();
            boolean valid = true;
            for (int i = 1; i < glyphs.size(); i++) {
                var a = glyphs.get(i - 1);
                var b = glyphs.get(i);
                int interval = Math.round((a.pitchY() - b.pitchY()) * 2 / gap);
                if (b.accidental() != family
                        || b.x() - a.x() < gap * .65f
                        || b.x() - a.x() > gap * 1.9f
                        || family != ScoreNoteEvent.ACCIDENTAL_NATURAL
                                && (!Float.isFinite(a.pitchY())
                                        || !Float.isFinite(b.pitchY())
                                        || Math.floorMod(interval, 7)
                                                != (family == ScoreNoteEvent.ACCIDENTAL_FLAT
                                                        ? 3
                                                        : 4))) valid = false;
            }
            if (!valid) continue;
            KeyVote vote =
                    family == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            ? KeyVote.cancellation(
                                    cancellationEvidence(
                                            labels, gray, width, height, glyphs, staff, candidates))
                            : KeyVote.signature(family * glyphs.size());
            if (!padded) {
                result.add(vote);
            } else if (vote.cancellation().cancels(prior)) {
                float endX = glyphs.get(glyphs.size() - 1).x();
                if (paddedCopy == null) {
                    paddedCopy = vote;
                    firstX = x;
                    lastX = endX;
                } else if (paddedCopy.cancellation().staffIndex() != staff.index
                        && paddedCopy.cancellation().pitchClasses().equals(vote.cancellation().pitchClasses())
                        && Math.abs(x - firstX) <= gap * .5f && Math.abs(endX - lastX) <= gap * .5f) {
                    result.add(paddedCopy);
                    result.add(vote);
                }
            }
        }
        if (result.isEmpty() && prior != null && Math.abs(prior) == 1) {
            for (CourtesyEnding ending : endings) {
                if (ending.lastMeasure() + 1 != onset || ending.staff().count != 1) continue;
                Staff staff = ending.staff();
                var owned = staff.provedContinuation;
                var optical = owned == null ? null : owned.courtesyCancellation;
                if (optical != null && Math.abs(optical.boundary()-ending.boundary()*width) > staff.gap*.85f)
                    optical = null;
                if (optical == null) optical = CourtesyCancellationClosing.atPaddedEnding(labels, gray, source,
                        width, height, ending.boundary() * width, staff.bottom, staff.gap);
                if (optical == null && staff.provedContinuation != null
                        && staff.provedContinuation.continuationOwnsStaff) {
                    var continuation=staff.provedContinuation;
                    float edge=ending.boundary()*width;
                    if(Math.abs(edge-continuation.continuationEnd)<staff.gap*2) {
                        int fringe=Math.round(edge+2*staff.gap);
                        var traced=CourtesyCancellationClosing.atTracedEnding(labels,gray,source,width,height,
                                fringe,continuation.gap,continuation.track);
                        if(traced!=null && Math.abs(traced.boundary()-edge)<staff.gap*.85f) optical=traced;
                    }
                }


                if (optical == null) continue;
                var glyph = new SignatureGlyph(optical.x(), ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        optical.pitchY());
                var proof = cancellationEvidence(labels, gray, width, height,
                        List.of(glyph), staff, candidates, optical);
                if (!proof.qualified() && provedCourtesyOpeningTreble(labels, gray, source,
                        width, height, staff, candidates, heads, optical.x())) {
                    proof = cancellationEvidence(labels, gray, width, height,
                            List.of(glyph), staff, candidates, optical, ScoreNoteEvent.CLEF_TREBLE);
                }

                if (proof.cancels(prior)) result.add(KeyVote.cancellation(proof));
            }
        }
        return result;
    }

    /**
     * A physically owned system can begin with a split G clef whose components
     * never become a complete semantic clef. Require the actual opening glyph
     * on both rasters, independently of the repaired right-edge geometry.
     */
    private static boolean provedCourtesyOpeningTreble(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Staff staff, List<AccidentalCandidate> candidates, List<Component> heads, float ending) {
        if (!sameRaster(gray, source) || gray == source || staff.producedRegions == null) return false;
        float opening = Float.POSITIVE_INFINITY;
        for (var measure : staff.producedRegions.keySet()) opening = Math.min(opening, measure.left() * width);
        if (!Float.isFinite(opening) || ending - opening < staff.gap * 8) return false;

        // Do not infer that the opening clef continues across a possible inline glyph.
        for (var candidate : candidates) {
            var glyph = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || glyph.minX() < opening
                    || glyph.maxX() >= ending || glyph.maxY() - glyph.minY() < staff.gap * 3.4f
                    || glyph.maxX() - glyph.minX() < staff.gap) continue;
            var frame = EnsembleKeySignatures.headerPrintedFrame(staff, glyph.centerX());
            if (glyph.centerY() >= frame.top - frame.gap*2 && glyph.centerY() <= frame.bottom + frame.gap*2)
                frame = courtesyLocalStaff(staff, frame, gray, source, width, height, glyph.centerX());
            if (glyph.centerY() >= frame.top - frame.gap && glyph.centerY() <= frame.bottom + frame.gap
                    && !courtesyTimedOwner(labels, gray, source, width, height, glyph, heads, frame)) {
                return false;
            }
        }

        var seed = EnsembleKeySignatures.headerPrintedFrame(staff, opening);
        float[] registered = null;
        for (float offset : new float[] {.5f, 1, 1.5f, 2}) {
            int x = Math.round(opening + offset * seed.gap);
            for (int step : new int[] {0, -1, 1, -2, 2, -3, 3, -4, 4}) {
                float floor = seed.bottom + seed.gap * step;
                var raw = PrintedDirectionStaff.printedRules(source, width, height, x, floor, seed.gap);
                var prepared = PrintedDirectionStaff.printedRules(gray, width, height, x, floor, seed.gap);
                if (raw == null || prepared == null || Math.abs(raw[0] - prepared[0]) > seed.gap * .2f
                        || Math.abs(raw[1] - prepared[1]) > seed.gap * .08f) continue;
                if (registered == null) registered = raw;
                else if (Math.abs(raw[0] - registered[0]) > seed.gap * .6f) {
                    return false;
                }
            }
        }
        if (registered == null) return false;
        float gap = registered[1], top = registered[0] - 4 * gap;
        int right = Math.round(opening - .25f * gap);
        for (float distance : new float[] {4, 4.5f, 5, 5.5f, 6, 6.5f, 7}) {
            int left = Math.round(opening - distance * gap);
            for (float span : new float[] {3.5f, 4.1f, 4.7f}) {
                int x1 = Math.min(right, left + Math.round(span * gap));
                if (PairedStaffHeader.isolatedTreble(labels, gray, width, height, left, x1, top, gap)
                        && PairedStaffHeader.isolatedTreble(labels, source, width, height, left, x1, top, gap))
                    return true;
            }
        }
        return false;
    }

    private static Staff courtesyLocalStaff(Staff staff, Staff nominal, byte[] prepared, byte[] source,
            int width, int height, float x) {
        var continuation=staff.provedContinuation;
        if (continuation == null || continuation.track == null || x < continuation.left || x > continuation.right
                || continuation.continuationSuffixOnly && x < continuation.continuationStart) return nominal;
        float[] expected=continuation.track.at(x);
        if(expected==null || Math.abs(expected[0]-nominal.bottom)<nominal.gap*.5f) return nominal;
        var a=PrintedDirectionStaff.printedRules(source,width,height,x,expected[0],expected[1]);
        var b=PrintedDirectionStaff.printedRules(prepared,width,height,x,expected[0],expected[1]);
        if(a==null || b==null || Math.abs(a[0]-b[0])>nominal.gap*.2f || Math.abs(a[1]-b[1])>nominal.gap*.08f
                || Math.abs(a[0]-expected[0])>nominal.gap*.3f) {
            float reach=2*expected[1];
            var left=continuation.track.at(x-reach);
            var right=continuation.track.at(x+reach);
            float slope=(right[0]-left[0])/(2*reach);
            a=OmrMeasurePostProcessor.localContrastFit(source,prepared,width,height,Math.round(x),
                    expected[0],expected[1],slope);
            if(a==null || Math.abs(a[0]-expected[0])>nominal.gap*.3f)return nominal;
            b=a;
        }
        float bottom=(a[0]+b[0])*.5f,gap=(a[1]+b[1])*.5f;
        return new Staff(bottom-4*gap,bottom,gap);
    }

    /** Report local musical ownership of a suspiciously tall clef-class component. */
    private static boolean courtesyTimedOwner(byte[] labels, byte[] prepared, byte[] source, int width,
            int height, Component glyph, List<Component> heads, Staff frame) {
        float gap = frame.gap;
        if (courtesyHasPrintedDownbeam(labels,prepared,source,width,height,glyph,heads,frame)) return true;

        for (Component head : heads) {
            if (head.centerX() <= glyph.minX() || head.centerX() > glyph.maxX() + .8f * gap
                    || head.minX() - glyph.minX() < gap * .65f || head.minX() - glyph.minX() > gap * 3
                    || head.centerY() < glyph.minY() || head.centerY() > glyph.maxY()) continue;
            int right = Math.min(glyph.maxX(), head.minX() - 1);
            if (right <= glyph.minX()) continue;
            int top = Math.max(glyph.minY(), Math.round(head.centerY() - gap * 1.8f));
            int bottom = Math.min(glyph.maxY(), Math.round(head.centerY() + gap * 1.8f));
            if (top >= bottom) continue;
            var seed = new Component(Math.min(glyph.area(), Math.round(gap * gap)), glyph.minX(), right,
                    top, bottom, (glyph.minX() + right) * .5f, head.centerY());
            if (rawNaturalAtSeed(prepared, width, height, seed, head, gap)
                    && rawNaturalAtSeed(source, width, height, seed, head, gap)) return true;
            // A tall label can also be the stem of a decoded beamed attack.
            // Require the same physical shaft and evidence it accounts for the label.
            if (glyph.minY() < frame.top + gap * .2f || head.centerX() > glyph.maxX()) continue;
            var sourceStem = attachedRawStem(source, width, height, head, gap);
            var preparedStem = attachedRawStem(prepared, width, height, head, gap);
            if (sourceStem == null || preparedStem == null || sourceStem[2] != preparedStem[2]
                    || Math.abs(sourceStem[0] - preparedStem[0]) > gap * .25f) continue;
            int x = (sourceStem[0] + preparedStem[0]) / 2;
            int first = sourceStem[2] > 0 ? head.maxY() : Math.max(sourceStem[1], preparedStem[1]);
            int last = sourceStem[2] > 0 ? Math.min(sourceStem[1], preparedStem[1]) : head.minY();
            first = Math.max(first, glyph.minY());
            last = Math.min(last, glyph.maxY());
            int owned = 0;
            for (int y = first; y <= last; y++) {
                if (labels[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) owned++;
            }
            int rows = last - first + 1;
            if (rows >= gap * 1.2f && owned >= rows * .65f) return true;
        }
        return false;
    }

    /** A bounded clef-class blob cannot claim two independently stemmed heads and their beam. */
    private static boolean courtesyHasPrintedDownbeam(byte[] labels, byte[] prepared, byte[] source,
            int width,int height,Component glyph,List<Component> heads,Staff frame) {
        float gap=frame.gap;
        if (glyph.minY() < frame.top + gap*.2f || glyph.maxY() < frame.bottom + gap*.4f
                || glyph.maxX()-glyph.minX() > gap*4.5f
                || BassClefHeaders.rawBassClef(glyph,labels,source,width,height,frame)
                || BassClefHeaders.rawBassClef(glyph,labels,prepared,width,height,frame)) return false;
        int[] first=null, last=null;
        for(var head:heads) {
            if(head.centerX()<glyph.minX() || head.centerX()>glyph.maxX() || head.centerY()<glyph.minY()
                    || head.centerY()>glyph.maxY() || head.centerY()<frame.top || head.centerY()>frame.bottom
                    || head.maxX()-head.minX()+1<gap*.65f || head.maxY()-head.minY()+1>gap*1.25f) continue;
            var a=attachedRawStem(source,width,height,head,gap);
            var b=attachedRawStem(prepared,width,height,head,gap);
            if(a==null || b==null || a[2]!=1 || b[2]!=1 || Math.abs(a[0]-b[0])>gap*.2f
                    || Math.abs(a[1]-b[1])>gap*.25f) continue;
            int x=(a[0]+b[0])/2,y=(a[1]+b[1])/2;
            if(x<glyph.minX()-2 || x>glyph.maxX()+2 || y<frame.bottom+gap*.65f
                    || y<glyph.maxY()-gap*.35f || y>glyph.maxY()+gap*.65f) continue;
            if(first==null || x<first[0])first=new int[]{x,y};
            if(last==null || x>last[0])last=new int[]{x,y};
        }
        if(first==null || last[0]-first[0]<gap*1.4f || last[0]-first[0]>gap*4
                || Math.abs(last[1]-first[1])>gap*.65f) return false;
        int span=last[0]-first[0]+1;
        for(int offset=-Math.round(gap*.65f);offset<=0;offset++) {
            int hits=0;
            for(int x=first[0]; x<=last[0];x++) {
                int y=first[1]+offset+Math.round((last[1]-first[1])*(x-first[0])/(float)(span-1));
                if(y<frame.bottom+gap*.45f || y>=height)break;
                int at=y*width+x;
                if((source[at]&255)<155 && (prepared[at]&255)<155)hits++;
            }
            if(hits>=span*.9f) {
                return true;
            }
        }
        return false;
    }

    /** Actual complete clef and actual staff frame bind each cancellation's musical lane. */
    static NaturalCancellation cancellationEvidence(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<SignatureGlyph> naturals,
            Staff staff,
            List<AccidentalCandidate> candidates) {
        return cancellationEvidence(labels, gray, width, height, naturals, staff, candidates, null);
    }

    private static NaturalCancellation cancellationEvidence(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<SignatureGlyph> naturals,
            Staff staff,
            List<AccidentalCandidate> candidates, CourtesyCancellationClosing.Witness optical) {
        return cancellationEvidence(labels, gray, width, height, naturals, staff, candidates,
                optical, ScoreNoteEvent.CLEF_UNKNOWN);
    }

    private static NaturalCancellation cancellationEvidence(
            byte[] labels, byte[] gray, int width, int height, List<SignatureGlyph> naturals,
            Staff staff, List<AccidentalCandidate> candidates, CourtesyCancellationClosing.Witness optical,
            int fallbackClef) {
        var classes = new ArrayList<Integer>();
        if (naturals.isEmpty() || naturals.size() > 7)
            return new NaturalCancellation(classes, staff.index, staff.count, false);
        float first = naturals.get(0).x();
        int clef = ScoreNoteEvent.CLEF_UNKNOWN;
        float lastClef = Float.NEGATIVE_INFINITY;
        for (AccidentalCandidate candidate : candidates) {
            Component c = candidate.component();
            if (c.maxX() >= first
                    || c.centerY() < staff.top - staff.gap * 2
                    || c.centerY() > staff.bottom + staff.gap * 2) continue;
            boolean treble = EnsembleKeySignatures.completeHeaderTreble(c, staff);
            boolean bass = !treble && BassClefHeaders.rawBassClef(c, labels, gray, width, height, staff);
            if ((!treble && !bass) || c.maxX() < lastClef) continue;
            int found = treble ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS;
            if (c.maxX() == lastClef && clef != found)
                return new NaturalCancellation(classes, staff.index, staff.count, false);
            clef = found;
            lastClef = c.maxX();
        }
        if (clef == ScoreNoteEvent.CLEF_UNKNOWN) clef = fallbackClef;
        if (clef == ScoreNoteEvent.CLEF_UNKNOWN)
            return new NaturalCancellation(classes, staff.index, staff.count, false);
        for (SignatureGlyph glyph : naturals) {
            float bottom;
            float gap;
            if (optical != null) {
                bottom = optical.staffBottom();
                gap = optical.gap();
            } else {
                Staff frame = courtesyPrintedFrame(staff, glyph.x(), width);
                if (frame == null)
                    return new NaturalCancellation(classes, staff.index, staff.count, false);
                bottom = frame.bottom;
                gap = frame.gap;
            }
            if (glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || !Float.isFinite(glyph.pitchY()) || !Float.isFinite(gap) || gap < 3 || gap > 64)
                return new NaturalCancellation(classes, staff.index, staff.count, false);
            float steps = (bottom - glyph.pitchY()) * 2 / gap;
            int step = Math.round(steps);
            if (!Float.isFinite(steps) || Math.abs(steps - step) > .35f)
                return new NaturalCancellation(classes, staff.index, staff.count, false);
            classes.add(Math.floorMod(clef + step, 7));
        }
        return new NaturalCancellation(classes, staff.index, staff.count, true);
    }

    static boolean prepayRawNaturalAttempt(
            RawCourtesyBudget budget, int w, int h, int seedArea, float gap) {
        long n = (long) w * h;
        long reach = Math.max(3, Math.round(gap * .6f));
        // The complete crop and worst-case run-flood/list production are paid
        // BEFORE allocating the mask or asking findComponents for any result.
        return budget.prepay(h * (2 * reach + 2) + 72 * n, 96 * n + 4096);
    }

    private static boolean prepayRawNaturalPart(RawCourtesyBudget budget, int w, int h, float gap) {
        long n = (long) w * h;
        // Same conservative per-part bounds as before; debit only when an
        // actual eligible part is about to be retained/classified/edge-checked.
        return budget.prepay(
                192 * n + 4L * w * (Math.max(2, Math.round(gap * .16f)) + 1), 6 * n + 4L * w + 192);
    }

    /** Necessary existing voter/bar predicates run before optional raw reconstruction. */
    private static boolean rawCourtesyBarPossible(
            byte[] gray,
            int width,
            int height,
            Component seed,
            float gap,
            Staff staff,
            RawCourtesyBudget budget) {
        if (budget == null) return false;
        int margin = Math.max(1, Math.round(gap * .16f));
        int left = Math.max(0, (int) Math.floor(seed.minX() - margin - gap * 1.5f) - 1);
        int right = Math.min(width - 1, (int) Math.ceil(seed.maxX() - gap * .25f) + 1);
        float maxGap =
                staff.pitchTrack != null
                        ? 64
                        : staff.printedPhase || staff.printedSlope ? staff.pitchGap : staff.gap;
        if (!Float.isFinite(maxGap) || maxGap < 3 || maxGap > 64 || right < left) return false;
        long columns = right - left + 1L;
        // Only verified tracks are interpolated; their frozen producers admit<=13 samples.
        if (!budget.prepay(columns * ((long) Math.ceil(32 * maxGap) + 512), columns * 128 + 128))
            return false;
        for (int x = right; x >= left; x--) {
            Staff frame = courtesyPrintedFrame(staff, x, width);
            if (frame != null && SignatureCancellationInk.fullStaffRule(gray, width, height, x, frame)) return true;
        }
        return false;
    }

    private static boolean prepayCourtesyGuards(
            RawCourtesyBudget budget,
            CourtesyNaturalBody body,
            int width,
            int height,
            float gap,
            Staff staff) {
        long w = body.component().maxX() - body.component().minX() + 3L;
        long h = body.component().maxY() - body.component().minY() + 3L;
        long n = w * h;
        long columns = 2L * (long) Math.ceil(gap) + 4;
        long from = Math.max(0, (long) Math.floor(body.component().minX() - gap * 1.5f));
        float maxGap =
                staff.pitchTrack != null
                        ? 64
                        : staff.printedPhase || staff.printedSlope ? staff.pitchGap : staff.gap;
        if (!Float.isFinite(maxGap) || maxGap < 3 || maxGap > 64) return false;
        long rows = Math.min(height, (long) Math.ceil(8 * maxGap) + 4);
        long work = 32 * n + columns * (1024 + 32 * rows * (width - from));
        long bytes = 5 * n + body.ink().length + 128 * columns + 512;
        return budget.prepay(work, bytes);
    }

    // A complete natural beyond an unplayed physical staff ending cancels the key.
    private static float provedNaturalCourtesyBoundary(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float regionRight,
            Staff staff,
            List<AccidentalCandidate> candidates) {
        return provedNaturalCourtesyBoundary(
                labels,
                gray,
                width,
                height,
                regionRight,
                staff,
                candidates,
                RawCourtesyBudget.unavailable());
    }

    private static float provedNaturalCourtesyBoundary(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float regionRight,
            Staff staff,
            List<AccidentalCandidate> candidates,
            RawCourtesyBudget rawCourtesy) {
        if (gray == null) return Float.NaN;
        float gap = staff.gap;
        for (var candidate : candidates) {
            var c = candidate.component();
            CourtesyNaturalBody rawOwned = null;
            if (c.centerX() < regionRight - gap * 4
                    || c.centerX() > regionRight + gap * 2
                    || c.centerY() < staff.top - gap * 2
                    || c.centerY() > staff.bottom + gap * 2) continue;
            if (AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)) {
                int cx = Math.round(c.maxX() + gap), cy = Math.round(c.centerY());
                Component crop = new Component(1, cx, cx, cy, cy, cx, c.centerY());
                if (!rawNaturalAtSeed(gray, width, height, c, crop, gap)) continue;
            } else {
                // A semantic connector is only a seed. All later ownership checks
                // use the complete independently proved raw body, never its fragment box.
                if (!rawCourtesyBarPossible(gray, width, height, c, gap, staff, rawCourtesy))
                    continue;
                CourtesyNaturalBody body =
                        rawCourtesyNaturalBody(gray, width, height, c, gap, rawCourtesy);
                if (body == null) continue;
                if (!prepayCourtesyGuards(rawCourtesy, body, width, height, gap, staff)) continue;
                c = body.component();
                rawOwned = body.withHeadOwnership(labels, width, height);
            }
            int right = Math.min(width - 1, Math.round(c.minX() - gap * .25f));
            int left = Math.max(0, Math.round(c.minX() - gap * 1.5f));
            for (int x = right; x >= left; x--) {
                Staff physical = rawOwned != null ? courtesyPrintedFrame(staff, x, width) : staff;
                if (physical == null || !SignatureCancellationInk.fullStaffRule(gray, width, height, x, physical)) continue;
                int barLeft = x;
                while (barLeft > left && SignatureCancellationInk.fullStaffRule(gray, width, height, barLeft - 1, physical))
                    barLeft--;
                if (x - barLeft + 1 > gap * .35f) {
                    x = barLeft;
                    continue;
                }
                boolean played = false;
                int top = Math.max(0, Math.round(physical.top - physical.gap * 2));
                int bottom = Math.min(height - 1, Math.round(physical.bottom + physical.gap * 2));
                for (int y = top; y <= bottom && !played; y++)
                    for (int xx = x + 1; xx < width; xx++)
                        if (labels[y * width + xx] == OmrMeasurePostProcessor.NOTEHEAD
                                        && (rawOwned == null || !rawOwned.ownsHead(xx, y))
                                || xx > x + gap * .25f
                                        && !(rawOwned != null
                                                ? rawOwned.owns(xx, y)
                                                : xx >= c.minX()
                                                        && xx <= c.maxX()
                                                        && y >= c.minY()
                                                        && y <= c.maxY())
                                        && labels[y * width + xx]
                                                == OmrMeasurePostProcessor.STEM_OR_REST) {
                            played = true;
                            break;
                        }
                int unownedInk = 0;
                for (int y = top; y <= bottom && !played; y++) {
                    float line = (y - physical.top) / physical.gap;
                    if (line >= -.18f && line <= 4.18f && Math.abs(line - Math.round(line)) < .18f)
                        continue;
                    for (int xx = Math.min(width - 1, Math.round(x + gap * .25f));
                            xx < width;
                            xx++) {
                        if ((gray[y * width + xx] & 255) >= 180) continue;
                        boolean owned =
                                rawOwned != null
                                        ? rawOwned.owns(xx, y)
                                        : xx >= c.minX()
                                                && xx <= c.maxX()
                                                && y >= c.minY()
                                                && y <= c.maxY();
                        for (int yy = Math.max(0, y - 1);
                                yy <= Math.min(height - 1, y + 1) && !owned;
                                yy++)
                            for (int nx = Math.max(0, xx - 1);
                                    nx <= Math.min(width - 1, xx + 1);
                                    nx++) {
                                byte label = labels[yy * width + nx];
                                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY
                                        || label == OmrMeasurePostProcessor.SYMBOL) {
                                    owned = true;
                                    break;
                                }
                            }
                        if (!owned && ++unownedInk > gap * gap * .15f) {
                            played = true;
                            break;
                        }
                    }
                }
                if (!played) return (barLeft + x) * .5f;
            }
        }
        return Float.NaN;
    }

    /** Use only the existing printed phase/slope or bounded verified track at this column. */
    private static Staff courtesyPrintedFrame(Staff staff, float x, int width) {
        if (staff.pitchTrack != null && staff.pitchTrack.verifiedAt(x)) {
            Staff frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
            return frame.gap >= 3 && frame.gap <= 64 ? frame : null;
        }
        if ((staff.printedPhase || staff.printedSlope)
                && Float.isFinite(staff.pitchBottom)
                && Float.isFinite(staff.pitchGap)
                && Float.isFinite(staff.pitchSlope)
                && staff.pitchGap >= 3
                && staff.pitchGap <= 64) {
            float bottom = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
            return new Staff(bottom - 4 * staff.pitchGap, bottom, staff.pitchGap);
        }
        return staff.printedPhase || staff.printedSlope ? null : staff;
    }

    /** Complete literal natural body for an unplayed line-ending cancellation. */
    static CourtesyNaturalBody rawCourtesyNaturalBody(
            byte[] gray,
            int width,
            int height,
            Component seed,
            float gap,
            RawCourtesyBudget rawCourtesy) {
        if (rawCourtesy == null
                || gray == null
                || !Float.isFinite(gap)
                || gap < 3
                || gap > 64
                || seed.minX() < 0
                || seed.minY() < 0
                || seed.maxX() >= width
                || seed.maxY() >= height
                || seed.maxX() < seed.minX()
                || seed.maxY() < seed.minY()
                || seed.maxX() - seed.minX() + 1 > gap * 1.80f
                || seed.maxY() - seed.minY() + 1 > gap * 3.70f) return null;
        if (!rawCourtesy.prepay(64, 128)) return null;
        for (int margin : new int[] {0, Math.max(1, Math.round(gap * .16f))})
            for (int threshold : new int[] {225, 180}) {
                int left = Math.max(0, seed.minX() - margin);
                int right = Math.min(width - 1, seed.maxX() + margin);
                int top = Math.max(0, Math.round(seed.centerY() - gap * 1.8f));
                int bottom = Math.min(height - 1, Math.round(seed.centerY() + gap * 1.8f));
                int w = right - left + 1, h = bottom - top + 1;
                if (!prepayRawNaturalAttempt(rawCourtesy, w, h, seed.area(), gap)) return null;
                byte[] ink = new byte[w * h];
                int reach = Math.max(3, Math.round(gap * .6f));
                int probe = Math.max(2, Math.round(gap * .2f));
                for (int y = top; y <= bottom; y++) {
                    int outside = 0, dark = 0;
                    for (int x = Math.max(0, left - reach);
                            x <= Math.min(width - 1, right + reach);
                            x++)
                        if (x < left || x > right) {
                            outside++;
                            if ((gray[y * width + x] & 255) <= threshold) dark++;
                        }
                    boolean rule = outside > 0 && dark >= outside * .8f;
                    for (int x = left; x <= right; x++) {
                        if ((gray[y * width + x] & 255) > threshold) continue;
                        if (rule
                                && (y < probe
                                        || y + probe >= height
                                        || (gray[(y - probe) * width + x] & 255) > threshold
                                        || (gray[(y + probe) * width + x] & 255) > threshold))
                            continue;
                        ink[(y - top) * w + x - left] = OmrMeasurePostProcessor.SYMBOL;
                    }
                }
                for (Component part : ComponentExtraction.findComponents(ink, w, h, OmrMeasurePostProcessor.SYMBOL)) {
                    if (part.area() < Math.max(gap * gap * .3f, seed.area() * .5f)
                            || Math.abs(top + (part.minY() + part.maxY()) * .5f - seed.centerY())
                                    > gap * .45f
                            || left + part.maxX() < seed.minX()
                            || left + part.minX() > seed.maxX()) continue;
                    if (!prepayRawNaturalPart(rawCourtesy, w, h, gap)) return null;
                    byte[] separate =
                            AccidentalPitchCenters.retainExactComponent(ink, w, h, part, OmrMeasurePostProcessor.SYMBOL);
                    if (ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, separate, w, h, left, top, gap))
                        continue;
                    float pitch =
                            AccidentalPitchCenters.naturalGlyphPitchCore(
                                    separate,
                                    w,
                                    h,
                                    new AccidentalCandidate(part, OmrMeasurePostProcessor.SYMBOL),
                                    gap,
                                    true);
                    if (Float.isFinite(pitch))
                        return new CourtesyNaturalBody(
                                new Component(
                                        part.area(),
                                        left + part.minX(),
                                        left + part.maxX(),
                                        top + part.minY(),
                                        top + part.maxY(),
                                        left + part.centerX(),
                                        top + part.centerY()),
                                separate,
                                w,
                                left,
                                top,
                                null,
                                top + pitch);
                }
            }
        return null;
    }

    // A blurred sharp can become two isolated small note masks. Require
    // both sloping bars, staggered spine tips and a following pitch owner.
    static void singleStaffSharpBars(byte[] labels, byte[] g, byte[] raw, int w, int h, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> bars, List<Component> fragments, List<Component> sharps) {
        var sorted = new ArrayList<>(heads);
        sorted.sort(java.util.Comparator.comparingDouble(Component::centerY));
        for (int i = 0; i < sorted.size(); i++) {
            var upper = sorted.get(i);
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, upper.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 24 || !smallCrossbar(upper, gap)) continue;
            for (int k = i + 1; k < sorted.size(); k++) {
                var lower = sorted.get(k);
                float dy = lower.centerY() - upper.centerY();
                if (dy > 1.24f * gap) break;
                if (dy < .8f * gap || Math.abs(upper.centerX() - lower.centerX()) > .27f * gap
                        || !smallCrossbar(lower, gap)) continue;
                int x = Math.round((upper.centerX() + lower.centerX()) * .5f);
                int y = Math.round((upper.centerY() + lower.centerY()) * .5f);
                if (!soloSharpInk(labels, g, w, h, x, y, gap)) continue;
                int bar = ScoreGeometry.containingMeasureForStaff(bars, x / (float) w, y / (float) h, staff, h);
                if (bar < 0) continue;
                for (var owner : heads) {
                    float dx = owner.centerX() - x;
                    if (dx < 1.2f * gap || dx > 1.95f * gap || owner.area() < .7f * gap * gap
                            || owner.centerX() > bars.get(bar).right() * w
                            || y < owner.minY() || y > owner.maxY()) continue;
                    if (!fragments.contains(upper)) fragments.add(upper);
                    if (!fragments.contains(lower)) fragments.add(lower);
                    sharps.add(new Component(upper.area() + lower.area(), upper.minX(), upper.maxX(),
                            upper.minY(), lower.maxY(), x, y));
                    break;
                }
            }
        }
        if (g == raw || !sameRaster(g, raw)) return;
        for (int i = 0; i < sorted.size(); i++) {
            var upper = sorted.get(i);
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, upper.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 24) continue;
            if (upper.area() <= 1.08f * gap * gap
                    && upper.maxX() - upper.minX() < 1.3f * gap && upper.maxY() - upper.minY() < 1.35f * gap
                    && !fragments.contains(upper)) {
                int start = i;
                while (start > 0 && upper.centerY() - sorted.get(start - 1).centerY() <= .7f * gap) start--;
                for (int k = start; k < sorted.size(); k++) {
                    var owner = sorted.get(k);
                    if (owner.centerY() - upper.centerY() > .7f * gap) break;
                    float dx = owner.centerX() - upper.centerX(), dy = Math.abs(owner.centerY() - upper.centerY());
                    if (dx < 1.2f * gap || dx > 1.82f * gap || dy < .32f * gap || dy > .7f * gap
                            || owner.area() < .9f * gap * gap) continue;
                    int y = Math.round(owner.centerY());
                    int x = Math.round(upper.centerX());
                    int bar = ScoreGeometry.containingMeasureForStaff(bars, x / (float) w, y / (float) h, staff, h);
                    if (bar < 0 || owner.centerX() > bars.get(bar).right() * w) continue;
                    boolean isolated = upper.area() <= .9f * gap * gap && dx <= 1.65f * gap;
                    boolean lowerBar = upper.centerY() > owner.centerY() && upper.area() >= .18f * gap * gap
                            && upper.maxX() < owner.minX();
                    for (int shift : new int[]{0, -1, 1, -2, 2}) {
                        int cx = x + shift;
                        if (!(isolated && Math.abs(shift) <= 1 && crossedSharp(g, w, h, cx, y, gap)
                                && crossedSharp(raw, w, h, cx, y, gap))
                                && !(lowerBar && lowerSharpBar(labels, g, raw, w, h, cx, y, gap))) continue;
                        fragments.add(upper);
                        int half = Math.round(gap);
                        if (sharps.stream().noneMatch(c -> Math.abs(c.centerX() - cx) < .3f * gap
                                && Math.abs(c.centerY() - y) < .3f * gap))
                            sharps.add(new Component(upper.area(), upper.minX(), upper.maxX(), y - half, y + half, cx, y));
                        break;
                    }
                    if (fragments.contains(upper)) break;
                }
            }
        }
    }

    // A staff rule can fill the sharp's center. If the lower stroke is
    // labeled as a note, require the complementary rising stroke and
    // both distant spine tips to retain their key-symbol labels.
    static boolean lowerSharpBar(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (gray == raw || !sameRaster(labels, gray) || !sameRaster(gray, raw)
                || gray.length != (long) w * h || !(gap >= 10 && gap <= 24)
                || x < gap || x + gap >= w || y < 1.5f * gap || y + 1.5f * gap >= h
                || !WrittenAccidentalSelection.crossbarInk(labels, gray, raw, w, h, x, y, gap)) return false;
        int radius = Math.round(.3f * gap), upper = 0;
        for (int d = -radius; d <= radius; d++) {
            int row = y - Math.round(.5f * gap) - Math.round(.42f * d);
            int at = row * w + x + d;
            if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && (gray[at] & 255) < 145 && (raw[at] & 255) < 145) upper++;
        }
        if (upper < .72f * (2 * radius + 1)) return false;
        for (int side = -1; side <= 1; side += 2) {
            int tips = 0;
            for (int i = 1; i <= 5; i++)
                for (int j = 10; j <= 14; j++) {
                    int at = (y - side * Math.round(j * gap / 10)) * w + x + side * Math.round(i * gap / 10);
                    if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY
                            && (gray[at] & 255) < 155 && (raw[at] & 255) < 155) tips++;
                }
            if (tips < 4) return false;
        }
        return true;
    }

    // If the classifier kept only one bar of a softened sharp, recover its
    // center from the pitch owner. Both rasters must independently show
    // crossed spines and two rising strokes separated by a lighter gap.
    static boolean crossedSharp(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h) return false;
        int dx = Math.round(.4f * gap), dy = Math.round(.2f * gap);
        int center = ink[y*w+x] & 255;
        int reach = Math.round(1.25f * gap);
        int corners = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            int mid = (y + sign * Math.round(.5f * gap)) * w + x;
            if (center - (ink[mid] & 255) < 55) return false;
            int left = (ink[mid-dx-dy*w] & 255) - (ink[mid-dx+dy*w] & 255);
            int right = (ink[mid+dx+dy*w] & 255) - (ink[mid+dx-dy*w] & 255);
            if (left + right < 90 || Math.min(left, right) < -25) return false;
            if (left >= 22) corners++;
            if (right >= 22) corners++;
            int radius = Math.round(.32f * gap);
            for (int i = -radius; i <= radius; i++)
                if ((ink[mid + i - Math.round(.42f * i) * w] & 255) > 125) return false;
            boolean spine = false;
            for (int col = Math.round(.18f * gap); col <= .4f * gap; col++) {
                int hits = 0;
                for (int v = -reach; v <= reach; v++)
                    if ((ink[(y+v)*w+x+sign*col] & 255) < 190) hits++;
                if (hits >= 1.72f * reach) spine = true;
            }
            if (!spine) return false;
        }
        return corners >= 3;
    }

    private static boolean smallCrossbar(Component c, float gap) {
        return c.area() >= 3 && c.area() <= .82f * gap * gap
                && c.maxX() - c.minX() + 1 <= 1.3f * gap && c.maxY() - c.minY() + 1 <= 1.15f * gap;
    }

    static boolean soloSharpInk(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h || (g[y*w+x] & 255) < 130)
            return false;
        int marked = 0;
        for (int sign : new int[]{-1, 1}) {
            int tips = 0, bars = 0;
            for (int dx = 1; dx <= 5; dx++)
                for (int dy = 9; dy <= 13; dy++) {
                    int p = (y - sign * Math.round(gap * dy / 10)) * w + x + sign * Math.round(gap * dx / 10);
                    if ((g[p] & 255) < 158) tips++;
                    if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) marked++;
                }
            for (int dx = -5; dx <= 5; dx++) {
                int offset = Math.round(dx * gap / 16);
                int p = (y + sign * Math.round(gap * .5f) - Math.round(offset * .42f)) * w + x + offset;
                if ((g[p] & 255) < 125) bars++;
            }
            if (tips < 6 || bars < 9) return false;
        }
        if (marked >= 12) return true;
        // With no key mask, require two uninterrupted spines and a rising
        // stroke across both sides of each bar. Reject ordinary stacked ovals.
        int dx = Math.round(.4f * gap), dy = Math.round(.2f * gap);
        int reach = Math.round(1.25f * gap);
        for (int sign : new int[]{-1, 1}) {
            int mid = (y + sign * Math.round(.5f * gap)) * w + x;
            int left = (g[mid-dx-dy*w] & 255) - (g[mid-dx+dy*w] & 255);
            int right = (g[mid+dx+dy*w] & 255) - (g[mid+dx-dy*w] & 255);
            if (Math.min(left, right) < 12 || left + right < 70) return false;
            boolean found = false;
            for (int col = Math.round(.15f * gap); col <= .46f * gap; col++) {
                int hits = 0;
                for (int v = -reach; v <= reach; v++)
                    if ((g[(y+v)*w+x+sign*col] & 255) < 172) hits++;
                if (hits >= 1.8f * reach) found = true;
            }
            if (!found) return false;
        }
        return true;
    }

    /** The private mask is produced once by exact-component retention and never escapes. */
    record CourtesyNaturalBody(
            Component component,
            byte[] ink,
            int width,
            int left,
            int top,
            byte[] heads,
            float pitchY) {
        // A model island belongs to the complete raw glyph only if the WHOLE
        // island is contained by that body and intersects its retained literal ink.
        // The one-pixel exterior proves the island was not clipped by this crop.
        CourtesyNaturalBody withHeadOwnership(byte[] labels, int pageWidth, int pageHeight) {
            int x0 = Math.max(0, component.minX() - 1), y0 = Math.max(0, component.minY() - 1);
            int x1 = Math.min(pageWidth - 1, component.maxX() + 1);
            int y1 = Math.min(pageHeight - 1, component.maxY() + 1);
            int w = x1 - x0 + 1, h = y1 - y0 + 1;
            boolean[] seen = new boolean[w * h];
            int[] queue = new int[w * h];
            byte[] owned = new byte[ink.length];
            for (int at = 0; at < seen.length; at++) {
                if (seen[at]
                        || labels[(y0 + at / w) * pageWidth + x0 + at % w]
                                != OmrMeasurePostProcessor.NOTEHEAD) continue;
                int count = 1;
                queue[0] = at;
                seen[at] = true;
                boolean contained = true, overlap = false;
                for (int i = 0; i < count; i++) {
                    int local = queue[i], x = local % w, y = local / w;
                    int gx = x0 + x, gy = y0 + y;
                    if (gx < component.minX()
                            || gx > component.maxX()
                            || gy < component.minY()
                            || gy > component.maxY()) contained = false;
                    if (owns(gx, gy)) overlap = true;
                    for (int yy = Math.max(0, y - 1); yy <= Math.min(h - 1, y + 1); yy++)
                        for (int xx = Math.max(0, x - 1); xx <= Math.min(w - 1, x + 1); xx++) {
                            int next = yy * w + xx;
                            if (!seen[next]
                                    && labels[(y0 + yy) * pageWidth + x0 + xx]
                                            == OmrMeasurePostProcessor.NOTEHEAD) {
                                seen[next] = true;
                                queue[count++] = next;
                            }
                        }
                }
                if (contained && overlap)
                    for (int i = 0; i < count; i++) {
                        int local = queue[i], gx = x0 + local % w, gy = y0 + local / w;
                        owned[(gy - top) * width + gx - left] = 1;
                    }
            }
            return new CourtesyNaturalBody(component, ink, width, left, top, owned, pitchY);
        }

        boolean ownsSeed(
                AccidentalCandidate seed, byte[] labels, int pageWidth, RawCourtesyBudget budget) {
            Component c = seed.component();
            if (c.minX() < component.minX()
                    || c.maxX() > component.maxX()
                    || c.minY() < component.minY()
                    || c.maxY() > component.maxY()) return false;
            long area = (long) (c.maxX() - c.minX() + 1) * (c.maxY() - c.minY() + 1);
            if (budget == null || !budget.prepay(8 * area + 32, 0)) return false;
            for (int y = c.minY(); y <= c.maxY(); y++)
                for (int x = c.minX(); x <= c.maxX(); x++)
                    if (seed.matches(labels[y * pageWidth + x]) && owns(x, y)) return true;
            return false;
        }

        boolean ownsHead(int x, int y) {
            int xx = x - left, yy = y - top;
            return xx >= 0
                    && xx < width
                    && yy >= 0
                    && yy < ink.length / width
                    && heads != null
                    && heads[yy * width + xx] != 0;
        }

        boolean owns(int x, int y) {
            int xx = x - left, yy = y - top;
            return xx >= 0
                    && xx < width
                    && yy >= 0
                    && yy < ink.length / width
                    && ink[yy * width + xx] != 0;
        }
    }
}
