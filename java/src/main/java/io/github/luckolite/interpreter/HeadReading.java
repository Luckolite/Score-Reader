// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.detectBeamCount;
import static io.github.luckolite.interpreter.DoubleSharpEvidence.completeRawSharpFromSeed;
import static io.github.luckolite.interpreter.GraceNoteOwnership.asEngravedGrace;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.ScoreGeometry.clamp;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueExit;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import io.github.luckolite.interpreter.PageNoteAnalysis.CrossHeadIdentity;
import java.util.ArrayList;
import java.util.List;

/** Resolve one proposed head against the page evidence. A rejected candidate never emits a note. */
final class HeadReading {
    private final PageNoteAnalysis page;
    private Component head;

    // Staff ownership can change while reconciling ledger evidence.
    private HighBassLedger highBass;
    private boolean interruptedTripleBass;
    private Component bassSpaceFlat;
    private boolean bassSpaceHead;
    private boolean stoppedLedger;
    private Staff sharedUpperLedger;
    private int followingSoloStep;
    private Staff staff;
    private CrossedLedgerDyads lowerCrossedDyad;
    private boolean supportedContinuationChord;
    private boolean midpointLedger;
    private RecoveredStaffHead recoveredHead;
    private int paleBassFlagStep;
    private Component openingOctavePartner;
    private boolean paleBassFlag;
    private boolean lowerOpeningQuarter;
    private boolean unpitched;
    private int[] crossStem;
    private Staff ledgerOwner;
    private int openingLedgerStep;
    private Staff physicalStaff;
    private boolean upperSpaceAtBeamBoundary;
    private Component displacedLedger;
    private float ledgerClearance;
    private int stackedLedgerStep;
    private int remoteSixthStep;
    private int sharedFarStep;
    private int compressedQuartetStep;
    private LongLowerLedgerTie longLedgerTie;
    private Component fadedLedgerBeamPeer;
    private int shortBeamedLedgerStep;
    private BassLedgerQuarter ledgerQuarter;
    private int crossedFlaggedStem;
    private LedgerGrace octaveGrace;
    private Component bassGraceCompanion;
    private int remoteBassDoubleStep;
    private int remoteBassStep;
    private int hookedStep;
    private boolean raisedThird;
    private int denseUpperLedgerStep;
    private boolean hollowOctave;
    private int outerSpaceStep;
    private int filledLedgerOctaveStep;
    private int fadedLowerLedgerStep;
    private int bareLowerChordSpaceStep;
    private boolean beamedBassLedgerThird;
    private boolean beamedBassLedgerFifth;
    private boolean bassLedgerThird;
    private int shallowBassLedgerStep;
    private int hollowThirdStep;
    private boolean splitHalf;
    private int pairedUpperLedgerStep;
    private int paleOpeningUpperStep;
    private boolean dottedFirstLedgerSpace;
    private boolean pairedLowerLedgerSpace;
    private boolean stretchedUpperLedgerSpace;
    private int thirdLedgerFlags;
    private boolean flaggedThirdLedgerSpace;
    private Staff insideOwner;
    private int compactLedger;
    private boolean ensembleFirst;
    private boolean ledgerBeam;

    // Geometry in the selected staff and measure.
    private float normalizedY;
    private int measureIndex;
    private MeasureRegion measure;
    private float position;
    private HeadFrames headFrames;
    private float[] displacedPhase;
    private float[] localPitch;
    private float localGap;
    private float localBottom;
    private int step;
    private boolean upperLedgerSpace;
    private Staff rhythmStaff;
    private int beamCount;

    // Preserve the initial reading alongside any repaired beam evidence.
    private int initialBeamCount;
    private boolean transportedBeamConsulted;
    private int beforeTransportedBeam;
    private int afterTransportedBeam;
    private int[] tremolo;
    private boolean finiteCapFilled;
    private ArrayList<String> admissions;
    private PrintedValueDecision printedValue;
    private int provedHalfShaft;
    private float unbeamedDuration;
    private int harmonicShaft;
    private float hollowSlope;
    private int augmentationDots;
    private float accidentalGap;
    private int writtenAccidental;
    private boolean fadedLedgerBeam;
    private boolean shortHighBassQuarter;
    private ScoreNoteEvent event;
    private boolean cachedLedgerHalf;
    private List<Component> unison;
    private WrittenAccidentalChoice writtenChoice;
    private List<AccidentalCandidate> crossCandidates;
    private boolean priorFingerOwnsFlat;
    private boolean priorTouchOwnsFlat;
    private boolean typedStackedAccidental;

    HeadReading(PageNoteAnalysis page, Component head) {
        this.page = page;
        this.head = head;
    }

    void read() {
        if (!locateStaff()) return;
        if (!admitHead()) return;
        if (!findLedgerSupport()) return;
        if (!resolveLedgerOwner()) return;
        if (!resolveStaffPosition()) return;
        if (!readStemAndBeams()) return;
        refineBeamCount();
        if (!readPrintedValue()) return;
        if (!resolveDuration()) return;
        if (!recordValueEvidence()) return;
        readWrittenAccidental();
        resolvePitch();
        readAugmentation();
        emitNotes();
    }

    private boolean locateStaff() {
        Staff closest = StaffHeadAssignment.nearestHeadStaff(page.staffs, head.centerY());
        highBass = BassLedgerEvidence.highBassLedger(
                page.labels, page.gray, page.annotationGray, page.width, page.height, head, closest, page.staffs, page.heads, page.paleBassOwners);
        // A proved two-ledger bass space can sit closer to the treble staff.
        // Keep its owner for clef and articulation lookup as well as pitch.
        if (highBass != null && highBass.step() == 13) page.paleBassOwners.put(head, highBass.staff());
        interruptedTripleBass = highBass == null && (highBass = BassLedgerEvidence.interruptedTripleBassLedger(
                page.labels, page.gray, page.annotationGray, page.width, page.height, head, closest, page.staffs, page.heads)) != null;
        if (highBass == null && closest != null && closest.count == 2) {
            Staff lower = closest.index == 1 ? closest : BassLedgerEvidence.firstStaffBelow(page.staffs, head.centerY());
            if (lower != null && lower.count == 2 && lower.index == 1) {
                highBass = BassLedgerEvidence.paleUpstemHighBass(page.labels, page.gray, page.annotationGray, page.width, page.height, head, lower, page.heads);
                if (highBass == null)
                    highBass = BassLedgerEvidence.closingUpperLedgerBassQuarter(page.labels, page.gray, page.annotationGray, page.width, page.height,
                            head, lower, page.measures, page.heads);
                if (highBass != null) {
                    page.bassLedgerRows.put(head, highBass.ownedLedgers());
                    page.paleBassOwners.put(head, highBass.staff());
                }
            }
        }
        var ledgerRows = closest != null && head.centerY() < closest.top
                ? CrossedChordRecovery.twoUpperLedgerBassSpace(page.gray, page.annotationGray, page.width, page.height, head, closest) : null;
        bassSpaceFlat = ledgerRows == null ? null
                : CrossedChordRecovery.flatBesideBassLedgerSpace(page.labels, page.gray, page.annotationGray, page.width, page.height, head, closest.pitchGap);
        if (ledgerRows != null && bassSpaceFlat == null)
            bassSpaceFlat = CrossedChordRecovery.slurJoinedFlatBesideBassLedgerSpace(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, head, closest.pitchGap, page.localAccidentals);
        bassSpaceHead = bassSpaceFlat != null;
        if (bassSpaceHead) page.bassLedgerRows.put(head, ledgerRows);
        stoppedLedger = closest != null && head.centerY() > closest.bottom + closest.gap * 1.65f
                && UpperLedgerEvidence.lowerHarmonicOnSharedUpstem(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, closest, page.heads);
        Staff proposedStaff = highBass != null ? highBass.staff()
                : stoppedLedger || bassSpaceHead ? closest : StaffHeadAssignment.staffForHead(page.labels, page.gray, page.width, page.height, page.staffs, head);
        sharedUpperLedger = highBass == null && !stoppedLedger && !bassSpaceHead
                ? SharedVoiceStems.sharedFlaggedUpperLedgerOwner(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, closest, page.staffs) : null;
        if (sharedUpperLedger != null) {
            proposedStaff = sharedUpperLedger;
            page.sharedFlaggedLedgers.add(head);
        }
        Staff soloCandidate = PrintedClefChanges.followingSoloCandidate(page.staffs, proposedStaff, closest, head);
        followingSoloStep = PrintedClefChanges.followingSoloLedgerStep(page.labels, page.gray, page.annotationGray,
                page.width, page.height, head, proposedStaff, soloCandidate);
        Staff nextLedgerStaff = followingSoloStep == 0 && proposedStaff != null
                && proposedStaff.count == 1 && proposedStaff.bottom < head.centerY()
                ? RemoteLedgerEvidence.followingInclinedLedgerStaff(page.gray, page.annotationGray, page.width, page.height, head, page.staffs) : null;
        if (nextLedgerStaff != null) followingSoloStep = 14;
        staff = nextLedgerStaff != null ? nextLedgerStaff
                : followingSoloStep == 0 ? proposedStaff : soloCandidate;
        lowerCrossedDyad = CrossedChordRecovery.sharedLowerCrossedLedgerDyad(page.labels, page.gray, page.annotationGray,
                page.width, page.height, head, staff, page.staffs, page.heads);
        if (lowerCrossedDyad != null) {
            staff = lowerCrossedDyad.staff();
            page.printedCrossedDyads.add(lowerCrossedDyad);
        }


        Staff chordOwner=StaffHeadAssignment.retainContinuationChordOwner(page.labels,page.gray,page.annotationGray,page.width,page.height,head,staff,page.staffs,page.heads);
        supportedContinuationChord =chordOwner!=staff;
        midpointLedger = false;
        staff = page.locallyResolved.isEmpty() ? chordOwner
                : PhysicalStaffOwnership.localRegionStaff(page.locallyResolved, head, chordOwner, page.labels, page.annotationGray, page.gray, page.width, page.height);

        recoveredHead = PrintedPitchSteps.recoveredStaffHead(page.staffs, page.recoveredFrames, staff, head, page.heads, page.curvedThirds,
                page.labels, page.gray, page.annotationGray, page.width, page.height);
        staff = page.narrowSteps.owner(head, staff, recoveredHead);
        if (staff == null) return false;
        paleBassFlagStep = LedgerPitchCorrection.paleOpeningBassFlagStep(page.labels, page.gray, page.annotationGray,
                page.width, page.height, head, staff, staff, page.measures, page.staffs, page.headComponents);
        openingOctavePartner = paleBassFlagStep == 0 && staff.index == 1
                && head.centerY() > staff.bottom + staff.gap * 1.45f
                && !page.measures.isEmpty() && head.centerX() < page.measures.get(0).right() * page.width
                ? LedgerPitchCorrection.openingLedgerOctavePartner(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, staff, page.measures, page.headComponents) : null;
        if (openingOctavePartner != null) {
            paleBassFlagStep = -5;
            page.openingLedgerOctave.put(head, openingOctavePartner);
        }
        paleBassFlag = paleBassFlagStep != 0;
        lowerOpeningQuarter = !paleBassFlag && lowerCrossedDyad == null
                && LedgerLineEvidence.openingCenteredLowerLedgerQuarter(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.measures, page.heads);
        return true;
    }

    private boolean admitHead() {
        if (page.recoveredFadedHeads.contains(head) && !page.recoveredCreaseGraces.containsKey(head)
                && LedgerHeadRecovery.onCompactGraceRail(head, page.compactGraceRails)) return false;
        if (OrnamentHeadExclusions.isHeavyRestCount(page.gray, page.width, page.height, head, staff)) return false;
        if (RailJunctionHeads.paleMarkOverBeam(head, staff, page.heads, page.labels, page.gray, page.annotationGray, page.width, page.height)) return false;
        if (!page.narrowSteps.containsKey(head) && SplitBeamRecovery.semanticFlagPocketHead(page.labels, page.gray, page.width, page.height, head, staff, page.heads)) return false;
        if (staff.count == 2 && staff.index == 0
                && head.centerY() > staff.bottom + 1.15f * staff.gap
                && head.centerY() < staff.bottom + 2.65f * staff.gap
                && FragmentedHeadRecovery.repeatedDirectionGlyph(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        Math.round(head.centerX()), Math.round(head.centerY()), staff.gap)) return false;
        if (head.area() <= .32f * staff.gap * staff.gap
                && head.maxY() - head.minY() + 1 <= .55f * staff.gap
                && head.maxX() - head.minX() + 1 <= staff.gap
                && (head.centerY() > staff.bottom + staff.gap || head.centerY() < staff.top - staff.gap)
                && FragmentedHeadRecovery.repeatedDirectionDash(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        Math.round(head.centerX()), Math.round(head.centerY()), staff.gap)) return false;
        if (DoubleBarAccidentals.bottomRuleMark(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)) return false;
        if (FragmentedHeadRecovery.detachedWordHead(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff)) return false;
        if (FragmentedHeadRecovery.pedalPetalAlias(page.gray, page.annotationGray, page.width, page.height, head, staff)
                || FragmentedHeadRecovery.risingBassBeamAlias(page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)) return false;
        if (FragmentedHeadRecovery.splitBassFlatTip(page.labels, page.gray, page.width, page.height, head, staff, page.headerGlyphs, page.measures)
                || FragmentedHeadRecovery.shortUpstemHookAlias(page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)) return false;
        if (RailJunctionHeads.miniatureRailJointHead(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)
                || RailJunctionHeads.terminalRailJointHead(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)
                || RailJunctionHeads.downstemRailCapHead(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads))
            return false;
        if (PrintedStaffDiscovery.dashedOpeningStaffHead(page.annotationGray, page.width, page.height, head, staff, page.measures)) return false;
        if (RailJunctionHeads.compactDownstemHookAliases(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)
                || RailJunctionHeads.compactDownstemBeamBodyAlias(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads))
            return false;
        if (RailJunctionHeads.interShaftDoubleBeamAlias(page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads)
                || RailJunctionHeads.interShaftStaffRailAlias(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads,
                        page.ownedDoubleBeamEnds)
                || RailJunctionHeads.inclinedBeamHeadAlias(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads))
            return false;

        int[] symbolStem = page.symbolCrosses.get(head);
        Component crossHead = symbolStem != null ? head
                : page.recoveredShadedChordHeads.contains(head)
                        ? null
                        : LedgerSpaceOwnership.unpitchedCrossHead(page.gray, page.width, page.height, head, staff);
        unpitched = crossHead != null;
        crossStem =
                crossHead == null
                        ? null
                        : symbolStem != null ? symbolStem : LedgerSpaceOwnership.unpitchedStem(page.gray, page.width, page.height, crossHead, staff.gap);
        if (unpitched) {
            // Raw crossing diagonals establish the head, but a printed shaft must own it.
            // A detached cross is not promoted into either a pitched or unpitched note.
            if (crossStem == null) return false;
            head = crossHead;
            if (!page.retainedCrossHeads.add(
                    new CrossHeadIdentity(
                            Math.round(head.centerX()),
                            Math.round(head.centerY()),
                            staff.index,
                            staff.count))) return false;
            // Heads far outside a staff require printed ledger lines. A nearby
            // text stroke can look like a stem, so a semantic stem alone cannot
            // promote a tempo digit or other text into an extreme pitch.
            // Cross-staff stems may assign a note to the other voice. Validate
            // its printed position against the nearest physical staff instead.

        }
        ledgerOwner = !unpitched && recoveredHead == null && lowerCrossedDyad == null
                && !paleBassFlag && !lowerOpeningQuarter && highBass == null && !bassSpaceHead && sharedUpperLedger == null
                ? UpperLedgerEvidence.upperLedgerOwner(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.staffs) : null;
        if (ledgerOwner != null) staff = ledgerOwner;
        openingLedgerStep = unpitched ? 0 : RemoteLedgerEvidence.openingFifthLedgerStep(
                page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads, page.measures);
        if (!unpitched && openingLedgerStep == 0)
            openingLedgerStep = RemoteLedgerEvidence.clippedOpeningSecondLedgerStep(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, head, staff, page.heads, page.measures);
        physicalStaff = ledgerOwner != null || lowerCrossedDyad != null || followingSoloStep != 0 || highBass != null || stoppedLedger || bassSpaceHead || openingLedgerStep != 0 || sharedUpperLedger != null
                ? staff : StaffHeadAssignment.physicalStaffForHead(page.labels, page.gray, page.annotationGray, page.width, page.height, page.staffs, head, staff);
        if (physicalStaff == null && page.gray != null && head.centerY() < staff.top - staff.gap * 4.5f) {
            Staff preceding = null;
            for (Staff candidate : page.staffs) {
                if (candidate.bottom < head.centerY()
                        && (preceding == null || candidate.bottom > preceding.bottom))
                    preceding = candidate;
            }
            if (preceding != null
                    && (UpperLedgerChains.highSoloLowerStaff(page.gray, page.width, page.height, head, preceding, staff)
                            || UpperLedgerChains.roundsToHighSoloStaff(
                                    page.gray, page.annotationGray, page.width, page.height, head, preceding, staff)))
                physicalStaff = staff;
        }
        if (physicalStaff == null) {
            physicalStaff = StaffHeadAssignment.curvedPairAt(staff, head.centerX()) ? staff : StaffHeadAssignment.nearestHeadStaff(page.staffs, head.centerY());
            if (!unpitched && StaffHeadAssignment.retainedSoloDyad(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    head, staff, physicalStaff, page.staffs, page.heads)) {
                physicalStaff = staff;
                supportedContinuationChord = true;
            } else if (!unpitched && staff != physicalStaff && physicalStaff != null
                    && staff.count == 1 && physicalStaff.count == 1 && staff.bottom < head.centerY()
                    && physicalStaff.top > head.centerY() && page.gray != page.annotationGray && sameRaster(page.gray, page.annotationGray)
                    && Math.abs(physicalStaff.top + staff.bottom - 2 * head.centerY()) <= .30f * staff.gap
                    && StaffHeadAssignment.midpointLedgerDyad(page.labels, page.gray, page.annotationGray, page.width, page.height, head,
                            RegionalPitchFrames.ownedHeadPitch(page.labels, page.gray, page.width, page.height, staff, head), page.heads)) {
                physicalStaff = staff;
                midpointLedger = true;
                supportedContinuationChord = true;
            } else if (!unpitched && StaffHeadAssignment.supportedDistantOwner(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    head, staff, physicalStaff)) physicalStaff = staff;
        }
        if (recoveredHead == null && !unpitched && physicalStaff == staff)
            recoveredHead = PrintedPitchSteps.curvedOpenLedger(staff, head, page.heads, page.measures, page.gray, page.annotationGray, page.width, page.height);
        return true;
    }

    private boolean findLedgerSupport() {
        if (recoveredHead != null || page.gray != null && physicalStaff != null) {
            float[] frame = recoveredHead != null ? recoveredHead.phase()
                    : RegionalPitchFrames.admissionPitch(page.labels, page.gray, page.width, page.height, physicalStaff, staff, head, page.annotationGray);
            physicalStaff = new Staff(frame[0] - 4 * frame[1], frame[0], frame[1]);
            physicalStaff.printedPhase = true;
        }
        if (!unpitched && physicalStaff != null && page.originalInk != null
                && !page.recoveredFadedHeads.contains(head) && !page.recoveredShadedChordHeads.contains(head)
                && !page.roundedLedgerGraces.contains(head)
                && FadedBeamEvidence.unownedArtworkHead(page.originalInk, page.width, page.height, head, physicalStaff, page.heads, page.illustrated))
            return false;
        if (!unpitched && physicalStaff != null
                && FadedBeamEvidence.paleHeaderInkHead(page.gray, page.width, page.height, head, physicalStaff)) return false;
        if (!paleBassFlag && physicalStaff != null && !page.roundedLedgerGraces.contains(head)
                && FragmentedHeadRecovery.unsupportedLedgerSurface(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff)) return false;
        upperSpaceAtBeamBoundary = physicalStaff != null
                && RemoteLedgerEvidence.upperSpaceAtDoubleBeamEdge(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.staffs, page.heads);
        displacedLedger = null;
        if (!paleBassFlag && !unpitched && physicalStaff != null && !page.roundedLedgerGraces.contains(head)
                && !page.accidentalGraces.contains(head)
                && LedgerHeadRecovery.unsupportedCompactLowerHead(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, page.heads)) {
            displacedLedger = LedgerHeadRecovery.displacedLedgerOwner(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, page.heads);
            if (displacedLedger == null) return false;
        }
        ledgerClearance = 1.8f;
        // An undersized detached head-like mark near the staff has no shaft to
        // establish notation ownership. Its printed ledger must do so.
        if (page.gray != null
                && physicalStaff != null
                && !page.roundedLedgerGraces.contains(head)
                && ((head.maxX() - head.minX() + 1 <= physicalStaff.pitchGap * .85f
                                && head.maxY() - head.minY() + 1 <= physicalStaff.pitchGap * .85f
                                && head.area() <= physicalStaff.pitchGap * physicalStaff.pitchGap * .5f)
                        || (head.maxX() - head.minX() + 1 <= physicalStaff.pitchGap * 1.35f
                                && HollowHeadEvidence.hasOpenCenter(page.labels, page.gray, page.width, page.height, head, physicalStaff.pitchGap)))
                && displacedLedger == null
                && attachedRawStem(page.gray, page.width, page.height, head, physicalStaff.pitchGap) == null)
            ledgerClearance = .95f;
        stackedLedgerStep = unpitched || physicalStaff == null || page.annotationGray == null || page.gray == null
                ? 0 : UpperLedgerEvidence.pairedUpperTripletLedgerStep(page.labels, page.gray, page.annotationGray, page.width, page.height, head,
                        physicalStaff, staff, page.staffs, page.heads);
        if (stackedLedgerStep == 0 && !unpitched && physicalStaff != null
                && page.annotationGray != null && page.gray != null)
            stackedLedgerStep = RemoteLedgerEvidence.sharedOctaveLedgerApex(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    head, physicalStaff, staff, page.staffs, page.heads);
        remoteSixthStep = 0;
        sharedFarStep = 0;
        compressedQuartetStep = 0;
        longLedgerTie = unpitched ? null : LedgerShaftOwnership.longLowerLedgerTie(
                page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads, page.measures);
        if (longLedgerTie != null) {
            var frame = RegionalPitchFrames.localStaffPitch(page.labels, page.gray, page.width, page.height, staff, head);
            physicalStaff = new Staff(frame[0] - 4 * frame[1], frame[0], frame[1]);
            physicalStaff.printedPhase = true;
            if (longLedgerTie.predecessor() != null) page.ledgerQuarterTies.put(head, longLedgerTie.predecessor());
            if (longLedgerTie.upperTie() != null)
                page.upperLedgerTies.put(longLedgerTie.upperTie().last(), longLedgerTie.upperTie().first());
        }
        fadedLedgerBeamPeer = unpitched || physicalStaff == null ? null
                : CrossedChordRecovery.fadedBassLedgerBeam(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.staffs, page.heads);
        shortBeamedLedgerStep = 0;
        ledgerQuarter = unpitched || physicalStaff == null || fadedLedgerBeamPeer != null
                ? null : CrossedChordRecovery.tiedBassLedgerQuarter(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.staffs, page.heads);
        crossedFlaggedStem = page.crossedFlaggedHeads.getOrDefault(head, 0);
        octaveGrace = unpitched ? null
                : LedgerShaftOwnership.slashedLedgerOctave(head, staff, page.heads, page.gray, page.annotationGray, page.width, page.height);
        bassGraceCompanion = unpitched || physicalStaff == null ? null
                : CrossedChordRecovery.compactBassGraceCompanion(page.gray, page.annotationGray, page.width, page.height, head,
                        physicalStaff, staff, page.heads);
        remoteBassDoubleStep = 0;
        remoteBassStep = 0;
        hookedStep = unpitched || physicalStaff == null ? 0
                : BassLedgerEvidence.hookedLedgerPair(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads);
        raisedThird = false;
        denseUpperLedgerStep = 0;
        hollowOctave = false;
        outerSpaceStep = 0;
        filledLedgerOctaveStep = 0;
        fadedLowerLedgerStep = 0;
        bareLowerChordSpaceStep = 0;
        beamedBassLedgerThird = !unpitched && physicalStaff != null
                && CrossedChordRecovery.beamedBassLedgerThird(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.heads);
        beamedBassLedgerFifth = !unpitched && physicalStaff != null && !beamedBassLedgerThird
                && CrossedChordRecovery.beamedBassLedgerFifth(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads);
        // A head admitted by an earlier ledger check still needs its chord's pitch evidence.
        bassLedgerThird = !unpitched && physicalStaff != null
                && !beamedBassLedgerThird && !beamedBassLedgerFifth
                && CrossedChordRecovery.openingBassLedgerThird(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.heads, page.measures);
        shallowBassLedgerStep = 0;
        hollowThirdStep = unpitched ? 0 : page.hollowLedgerThirds.getOrDefault(head, 0);
        splitHalf = !unpitched && physicalStaff != null
                && UpperLedgerEvidence.dividedUpperHalf(page.gray, page.annotationGray, page.width, page.height, head, staff, page.heads);
        pairedUpperLedgerStep = splitHalf ? 12 : !unpitched && physicalStaff != null
                ? StaffHeadAssignment.pairedTrebleLedger(page.labels, page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads) : 0;
        paleOpeningUpperStep = 0;
        dottedFirstLedgerSpace = false;
        pairedLowerLedgerSpace = !unpitched && physicalStaff != null
                && LedgerShaftOwnership.pairedDownstemFirstLedgerSpace(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.heads, page.measures);
        stretchedUpperLedgerSpace = !unpitched && physicalStaff != null
                && staff.count == 2 && staff.index == 0 && physicalStaff.index == 0
                && LedgerShaftOwnership.pairedStretchedUpperLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head,
                        physicalStaff.pitchBottom, physicalStaff.pitchGap);
        thirdLedgerFlags = unpitched ? 0
                : SharedVoiceStems.flaggedThirdLedgerCount(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff);
        flaggedThirdLedgerSpace = thirdLedgerFlags > 0;
        insideOwner = null;
        compactLedger = 0;
        ensembleFirst = false;
        ledgerBeam = false;
        return true;
    }

    private boolean resolveLedgerOwner() {
        if (ledgerOwner == null && recoveredHead == null && !supportedContinuationChord && crossedFlaggedStem == 0
                && lowerCrossedDyad == null && !flaggedThirdLedgerSpace
                && !lowerOpeningQuarter && hookedStep == 0
                && !stretchedUpperLedgerSpace
                && !pairedLowerLedgerSpace
                && !paleBassFlag
                && pairedUpperLedgerStep == 0 && hollowThirdStep == 0
                && page.gray != null
                && physicalStaff != null
                && (head.centerY() < physicalStaff.top - physicalStaff.gap * ledgerClearance
                        || head.centerY()
                                > physicalStaff.bottom + physicalStaff.gap * ledgerClearance)
                && (unpitched || !UpperLedgerChains.faintStemlessLedgerAdmission(
                        page.labels, page.gray, page.originalInk, page.width, page.height, head, staff, page.staffs))
                && !upperSpaceAtBeamBoundary
                && !page.longLedgerSteps.containsKey(head)
                && !page.narrowSteps.containsKey(head)
                && !PrintedNoteValues.hollowSecondLedger(page.unlabelledHalfShafts, head, staff, page.gray, page.annotationGray, page.width, page.height)
                && openingLedgerStep == 0 && sharedUpperLedger == null && bassGraceCompanion == null && octaveGrace == null && stackedLedgerStep == 0
                && !stoppedLedger
                && highBass == null
                && longLedgerTie == null
                && !page.ledgerHalfUnisonCache.containsKey(head)
                && !(page.sharedLedgerBodies != null && page.sharedLedgerBodies.containsKey(head))
                && !(page.sharedUpperLedgerRails != null && page.sharedUpperLedgerRails.containsKey(head))
                && !page.wideLedgerThirdHeads.contains(head)
                && !StaffHeadAssignment.curvedLedgerChain(page.gray, page.annotationGray, page.width, page.height, head, staff, physicalStaff)
                && !(CrossedChordRecovery.hasHeadLedgerSupport(
                        page.labels,
                        page.gray,
                        page.width,
                        page.height,
                        head,
                        physicalStaff,
                        page.roundedLedgerGraces.contains(head),
                        page.staffs, page.heads)
                        && (page.roundedLedgerGraces.contains(head)
                                || LedgerHeadRecovery.upperLedgerSourcePhase(page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.gray)
                                || LedgerHeadRecovery.curvedLedgerBeamEnd(page.labels, page.gray, page.annotationGray, page.width, page.height,
                                        head, physicalStaff, page.staffs, page.heads)
                                || LedgerHeadRecovery.sharedDescendingBassLedger(page.labels, page.gray, page.annotationGray, page.width, page.height,
                                        head, staff, page.heads)))
                && !LedgerHeadRecovery.upperWholeOctaveOnLedger(
                        page.labels, page.gray, page.width, page.height, head, physicalStaff, staff, page.staffs, page.heads)
                && !bassSpaceHead
                && !(dottedFirstLedgerSpace = LedgerShaftOwnership.pairedDottedFirstLedgerSpace(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads, page.measures))
                && (paleOpeningUpperStep = LedgerHeadRecovery.paleOpeningUpperLedgerStep(page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.heads, page.measures)) == 0
                && !RemoteLedgerEvidence.fixedPhaseUpperLedgerShaft(page.labels, page.gray, page.annotationGray, page.width, page.height, head,
                        physicalStaff, staff)
                && (unpitched || (highBass = RemoteLedgerEvidence.slopedBassLedger(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, staff)) == null)
                && !LedgerHeadRecovery.slashedGraceLedgerChain(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff,
                        page.staffs, page.heads, page.measures)
                && !LedgerHeadRecovery.palePairedLedgerGrace(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff,
                        page.staffs, page.heads, page.measures)
                && !UpperLedgerEvidence.sharedWideUpperLedgerChord(
                        page.labels,
                        page.gray,
                        page.annotationGray,
                        page.width,
                        page.height,
                        head,
                        physicalStaff,
                        staff,
                        page.staffs,
                        page.heads)
                && !UpperLedgerEvidence.sharedBeamedUpperOctave(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff,
                        page.staffs, page.heads, !page.rejectedLedgerRows.isEmpty())
                && !UpperLedgerEvidence.sharedBeamedUpperSixthLedger(
                        page.labels,
                        page.gray,
                        page.annotationGray,
                        page.width,
                        page.height,
                        head,
                        physicalStaff,
                        staff,
                        page.staffs,
                        page.heads)
                && !UpperLedgerEvidence.filledBeamedDyadLedger(
                        page.labels,
                        page.gray,
                        page.annotationGray,
                        page.width,
                        page.height,
                        head,
                        physicalStaff,
                        page.staffs,
                        page.heads)
                && !RemoteLedgerEvidence.closedDoubleRailUpperLedger(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, physicalStaff,
                        staff, page.staffs, page.heads, page.closingLedgerSixths)
                && (outerSpaceStep = UpperLedgerEvidence.stretchedOuterSpace(head, physicalStaff, staff, page.heads,
                        page.gray, page.annotationGray, page.width, page.height)) == 0
                && !UpperLedgerEvidence.shortLedgerSpaceOctave(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads)
                && !RemoteLedgerEvidence.linkedHighLedgerSixth(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, physicalStaff,
                        staff, page.staffs, page.heads)
                && (sharedFarStep = RemoteLedgerEvidence.pairedFarLedgerSixthStep(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.staffs, page.heads)) == 0
                && (remoteSixthStep = RemoteLedgerEvidence.closedRemoteSixthQuartetStep(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, physicalStaff, staff, page.staffs, page.heads)) == 0
                && (compressedQuartetStep = LedgerLineEvidence.compressedLedgerQuartetStep(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, physicalStaff, staff, page.staffs, page.heads, page.measures)) == 0
                && (shortBeamedLedgerStep = LedgerLineEvidence.shortBeamedLedgerStep(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, physicalStaff, staff, page.staffs, page.heads, page.measures)) == 0
                && (shortBeamedLedgerStep = LedgerLineEvidence.closedScalarLedgerStep(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, page.staffs, page.heads, page.measures)) == 0
                && !(physicalStaff.count == 1 && staff.count == 1
                        && head.centerY() < physicalStaff.top - 2 * physicalStaff.pitchGap
                        && page.annotationGray != null
                        && ArtificialHarmonics.filledQuarterCore(page.gray, page.width, page.height,
                                head.centerX(), head.centerY(), physicalStaff.pitchGap)
                        && ArtificialHarmonics.filledQuarterCore(page.annotationGray, page.width, page.height,
                                head.centerX(), head.centerY(), physicalStaff.pitchGap)
                        && ArtificialHarmonics.beamedLedgerFourth(page.labels, page.gray, page.annotationGray, page.width, page.height,
                                head.centerX(), head.centerY(), physicalStaff.pitchGap))
                && !UpperLedgerEvidence.upperLedgerHeadOnSingleRail(
                        page.labels,
                        page.gray,
                        page.annotationGray,
                        page.width,
                        page.height,
                        head,
                        physicalStaff,
                        staff,
                        page.staffs,
                        page.heads, page.measures)
                && fadedLedgerBeamPeer == null && ledgerQuarter == null
                && (fadedLowerLedgerStep = CrossedChordRecovery.fadedSecondLowerLedgerStep(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff)) == 0
                && (bareLowerChordSpaceStep = CrossedChordRecovery.paleDownstemBassChordSpace(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads)) == 0
                && !(hollowOctave = LedgerLineEvidence.hollowLedgerOctave(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads))
                && (filledLedgerOctaveStep = LedgerLineEvidence.filledLedgerLineOctave(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads)) == 0
                && (remoteBassDoubleStep = BassLedgerEvidence.remoteBassClosingDoubleStep(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, staff, page.heads)) == 0
                && (remoteBassStep = BassLedgerEvidence.remoteBassLedgerStep(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff)) == 0
                && (denseUpperLedgerStep = BassLedgerEvidence.denseUpperLedgerRun(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, head, physicalStaff, staff, page.heads)) == 0
                && (shallowBassLedgerStep = LedgerLineEvidence.openingBassLedgerArch(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads, page.measures)) == 0
                && !(raisedThird = AccidentalPitchEvidence.raisedLedgerThird(page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, staff, page.heads))
                && !beamedBassLedgerThird && !beamedBassLedgerFifth && !bassLedgerThird
                && !LedgerSpaceOwnership.ensembleLedgerSpace(page.labels, page.annotationGray, page.width, page.height, head, staff, page.heads)
                && !(ensembleFirst = staff.count >= 3 && !unpitched && physicalStaff != staff
                        && head.centerY() > staff.bottom + staff.pitchGap
                        && LedgerShaftOwnership.stretchedEnsembleLedger(page.gray, page.width, page.height, head.centerX(), head.centerY(), staff.pitchGap)
                        && LedgerShaftOwnership.stretchedEnsembleLedger(page.annotationGray, page.width, page.height,
                                head.centerX(), head.centerY(), staff.pitchGap))
                && !(ledgerBeam = staff.count >= 3
                        && InnerLedgerBeam.proved(page.gray, page.labels, page.width, page.height, Math.round(head.centerX()),
                                Math.round(head.centerY()), staff.top, staff.gap))
                && !(page.recoveredShadedChordHeads.contains(head)
                        && ShadedChordHeadRecovery.hasLedgerRails(
                                page.gray,
                                page.width,
                                page.height,
                                head.minX(),
                                head.maxX(),
                                head.centerY(),
                                physicalStaff.top,
                                physicalStaff.bottom,
                                physicalStaff.gap))
                && (compactLedger = CompactLedgerSteps.compactLedgerStep(head, StaffHeadAssignment.nearestHeadStaff(page.staffs, head.centerY()),
                        page.labels, page.gray, page.annotationGray, page.width, page.height)) == 0
                && ((insideOwner = AccidentalRailEvidence.innerLedgerStaff(head, page.staffs)) == null
                        || (compactLedger = AccidentalRailEvidence.innerSpaceStep(head, insideOwner,
                                page.labels, page.gray, page.annotationGray, page.width, page.height)) == 0)) {
            if (unpitched || insideOwner != null || followingSoloStep != 0
                    || (followingSoloStep = CrossedChordRecovery.reachingSoloLedger(page.gray, page.annotationGray, page.width, page.height,
                            head, physicalStaff, staff, page.heads)) == 0) return false;
            physicalStaff = staff;
        }
        if (insideOwner != null) staff = insideOwner;
        float normalizedX = head.centerX() / page.width;
        normalizedY = head.centerY() / page.height;
        measureIndex = PrintedPitchSteps.noteMeasure(head, staff, page.measures, page.gray, page.width, page.height,
                recoveredHead, page.longLedgerSteps.containsKey(head));
        if (measureIndex < 0) return false;
        return true;
    }

    private boolean resolveStaffPosition() {
        measure = page.measures.get(measureIndex);
        if (PrintedPitchSteps.nonNoteAtRule(page.measures, measureIndex, measure, staff, head,
                page.gray, page.annotationGray, page.width, page.height)) return false;
        position =
                ((octaveGrace != null ? octaveGrace.x() : bassGraceCompanion == null ? page.ruledHalfChordColumns.getOrDefault(head, head.centerX()) : bassGraceCompanion.centerX()) / page.width - measure.left())
                        / Math.max(0.0001f, measure.right() - measure.left());
        float[] nominalPitch = recoveredHead != null ? recoveredHead.phase()
                : RegionalPitchFrames.refitUnverifiedHeadPitch(page.labels, page.gray, page.annotationGray, page.width, page.height, staff, head, unpitched);
        if (staff.pitchTrack != null && !staff.printedPhase && staff.clipped == null && staff.count >= 3) {
            int shift = PrintedPitchSteps.missingOuterRule(page.gray, page.width, page.height, head.centerX(), nominalPitch[0], nominalPitch[1]);
            if (shift != 0 && (page.annotationGray == page.gray || shift == PrintedPitchSteps.missingOuterRule(page.annotationGray,
                    page.width, page.height, head.centerX(), nominalPitch[0], nominalPitch[1])))
                nominalPitch = new float[]{nominalPitch[0] + shift * nominalPitch[1], nominalPitch[1]};
        }
        headFrames = RegionalPitchFrames.resolvedHeadFrames(staff, head, page.labels, page.gray, page.annotationGray, page.width, page.height,
                measure, nominalPitch, recoveredHead, unpitched, page.heads);
        if (!unpitched && headFrames.displacedPitch() == null && page.curvedThirds.containsKey(head))
            headFrames = new HeadFrames(page.curvedThirds.get(head).phase(), page.curvedThirds.get(head).phase(), false);
        displacedPhase = headFrames.displacedPitch();
        localPitch = displacedPhase == null ? nominalPitch : displacedPhase;
        if (recoveredHead == null && !page.recoveredFrames.isEmpty()
                && PrintedPitchSteps.unsupportedClosingTransfer(page.recoveredFrames, staff, head, localPitch,
                        page.labels, page.gray, page.annotationGray, page.width, page.height)) return false;
        localGap = localPitch[1];
        if (PrintedPitchSteps.unsupportedTerminalHead(staff, page.measures, measureIndex, measure, page.width, page.height, normalizedY,
                page.continuedBeamHeads.contains(head), page.gray, head, localPitch, localGap)) return false;
        localBottom =
                displacedPhase != null ? localPitch[0]
                        : AccidentalPitchCenters.printedLedgerBottom(page.gray, page.width, page.height, head, localPitch[0], localGap);
        step = compactLedger != 0 ? compactLedger : page.longLedgerSteps.containsKey(head) ? page.longLedgerSteps.get(head) : page.narrowSteps.containsKey(head) ? page.narrowSteps.get(head) : ensembleFirst ? -3 : hollowThirdStep != 0 ? hollowThirdStep : flaggedThirdLedgerSpace ? -7
                : headFrames.lowerStep() != 0 ? headFrames.lowerStep()
                : displacedPhase != null ? Math.round((localBottom - head.centerY()) * 2 / localGap)
                : lowerCrossedDyad != null ? -6
                : followingSoloStep != 0 ? followingSoloStep
                : longLedgerTie != null ? -7 : highBass != null ? highBass.step()
                : bassSpaceHead || fadedLedgerBeamPeer != null || ledgerQuarter != null ? 13
                : sharedUpperLedger != null ? -4
                : pairedLowerLedgerSpace ? -3
                : pairedUpperLedgerStep != 0 ? pairedUpperLedgerStep
                : openingLedgerStep != 0 ? openingLedgerStep
                : dottedFirstLedgerSpace || stretchedUpperLedgerSpace ? 11
                : paleOpeningUpperStep != 0 ? paleOpeningUpperStep
                : remoteBassDoubleStep != 0 ? remoteBassDoubleStep
                : remoteBassStep != 0 ? remoteBassStep
                : raisedThird ? 17
                : denseUpperLedgerStep != 0 ? denseUpperLedgerStep
                : hollowOctave ? 18
                : outerSpaceStep != 0 ? outerSpaceStep
                : filledLedgerOctaveStep != 0 ? filledLedgerOctaveStep
                : paleBassFlag ? paleBassFlagStep
                : bassGraceCompanion != null ? -5
                : shallowBassLedgerStep != 0 ? shallowBassLedgerStep
                : beamedBassLedgerFifth ? 12
                : bassLedgerThird || beamedBassLedgerThird ? 11
                : bareLowerChordSpaceStep != 0 ? bareLowerChordSpaceStep
                : fadedLowerLedgerStep != 0 ? fadedLowerLedgerStep
                : stackedLedgerStep != 0 ? stackedLedgerStep
                : sharedFarStep != 0 ? sharedFarStep
                : remoteSixthStep != 0 ? remoteSixthStep
                : compressedQuartetStep != 0 ? compressedQuartetStep
                : shortBeamedLedgerStep != 0 ? shortBeamedLedgerStep
                : upperSpaceAtBeamBoundary ? 17
                : unpitched ? PrintedPitchSteps.printedPitchStep(page.gray, page.width, page.height, head, localBottom, localGap)
                : LedgerPitchCorrection.staffLedgerStep(staff, page.gray, page.annotationGray, page.width, page.height, head, localBottom, localGap);
        if (ledgerOwner != null && step >= 15 && (step & 1) != 0
                && UpperLedgerEvidence.ledgerLineInsteadOfSpace(page.gray, page.annotationGray, page.width, Math.round(head.centerX()),
                        Math.round(head.centerY()), ledgerOwner.pitchGap)) step--;
        if (!unpitched && step >= 1 && step <= 7 && (step & 1) != 0
                && localGap >= 10 && localGap <= 28 && staff.pitchTrack != null
                && staff.pitchTrack.verifiedAt(head.centerX())
                && head.maxX() - head.minX() + 1 <= localGap * .7f
                && head.maxY() - head.minY() + 1 <= localGap * .7f
                && page.annotationGray != page.gray && sameRaster(page.gray, page.annotationGray)) {
            float ruleY = localBottom - (step - 1) * localGap * .5f;
            float offset = ruleY - head.centerY() - localGap * .25f;
            int cx = Math.round(head.centerX());
            if (offset >= 0 && offset <= .5f
                    && LedgerPitchCorrection.splitRuleBody(page.gray, page.width, page.height, cx, ruleY, localGap)
                    && LedgerPitchCorrection.splitRuleBody(page.annotationGray, page.width, page.height, cx, ruleY, localGap)) step--;
        }
        if (!unpitched) step = LedgerPitchCorrection.compressedBassStep(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, step);
        if (ledgerBeam) step = 11;
        if (!unpitched && step == -2 && staff.count >= 3 && head.centerY() - localBottom > 1.14f * localGap
                && LedgerSpaceRails.firstBelow(page.gray, page.labels, page.width, page.height,
                        Math.round(head.centerX()), Math.round(head.centerY()), localGap)
                && LedgerSpaceRails.firstBelow(page.annotationGray, page.labels, page.width, page.height,
                        Math.round(head.centerX()), Math.round(head.centerY()), localGap))
            step = -3;
        if ((step == -6 || step == 12 || step == 14)
                && LedgerSpaceOwnership.ensembleLedgerSpace(page.labels, page.annotationGray, page.width, page.height, head, staff, page.heads))
            step += step < 0 ? 1 : -1;
        if (head.maxY() == page.height - 1 && SlashedDyadRecovery.clippedChordHead(head, staff, page.height, page.heads)) {
            int restored = Math.round((localBottom - head.minY()) * 2 / localGap - 1);
            if (step == restored + 1) step = restored;
        }
        if (staff.clipped != null && head.maxY() == page.height - 1 && step == 1
                && Math.abs(localBottom - head.minY() - .5f * localGap) < .16f * localGap
                && head.maxX() - head.minX() >= .75f * localGap) step = 0;
        if (!unpitched && step == 8
                && PrintedPitchSteps.clippedUpperStaffSpace(page.gray, page.annotationGray, page.width, page.height, head, localBottom, localGap))
            step = 7;
        if (!unpitched && displacedPhase == null && followingSoloStep == 0 && staff.count == 1 && step >= 12 && openingLedgerStep == 0
                && stackedLedgerStep == 0 && sharedFarStep == 0 && remoteSixthStep == 0 && compressedQuartetStep == 0
                && shortBeamedLedgerStep == 0
                && !upperSpaceAtBeamBoundary) {
            int compressed = LedgerLineEvidence.compressedUpperLedgerPitch(page.gray, page.annotationGray, page.width, page.height, head,
                    localPitch[0], localGap, step, true);
            step = compressed != step ? compressed : LedgerLineEvidence.expandedLedgerDyadPitch(
                    page.gray, page.annotationGray, page.width, page.height, head, page.heads, localPitch[0], localGap, step);
            if ((step == 16 || step == 18)
                    && AccidentalPitchCenters.thirdLedgerOnPrintedStaff(page.gray, page.annotationGray, page.width, page.height, head,
                            localPitch[0] - (step - 14) * localGap * .5f, localGap)
                    && !AccidentalPitchCenters.higherLedgerOnPrintedStaff(page.gray, page.annotationGray, page.width, page.height, head,
                            localPitch[0], localGap, step))
                step = 14;
        }
        if (!unpitched && step == -4 && LedgerShaftOwnership.firstLedgerSpace(staff.count,
                page.gray, page.annotationGray, page.width, page.height, head.centerX(), head.centerY(), localBottom, localGap))
            step = -3;
        else if (!unpitched && staff.count == 1 && step == -3
                && Math.round((localBottom - head.centerY()) * 2 / localGap) == -4
                && page.annotationGray != null && page.gray != null && page.annotationGray.length == page.gray.length
                && AccidentalPitchCenters.asymmetricSecondLowerLedger(page.gray, page.width, page.height, head, localBottom, localGap)
                && AccidentalPitchCenters.asymmetricSecondLowerLedger(page.annotationGray, page.width, page.height, head, localBottom, localGap))
            step = -4;
        if (!unpitched && !bassSpaceHead && fadedLedgerBeamPeer == null && ledgerQuarter == null
                && staff.count == 2 && staff.index == 1 && step == 13
                && LedgerLineEvidence.expandedSecondUpperLedger(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap)) step = 12;
        if (!unpitched && staff.count == 2 && staff.index == 1 && step == 14
                && (LedgerLineEvidence.expandedUpperBassLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head, localPitch[0],
                        localGap)
                    || LedgerLineEvidence.literalTwoLedgerBassSpace(page.gray, page.annotationGray, page.width, page.height, head, localPitch[0],
                        localGap))) step = 13;
        if (!unpitched && staff.count == 2 && staff.index == 0
                && UpperLedgerChains.expandedUpperLedgerLine(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap, step)) step--;
        if (!unpitched && staff.count == 2 && staff.index == 0 && step == 17
                && UpperLedgerChains.crossedFourthUpperLedger(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap)) step = 16;
        if (!unpitched && !bassLedgerThird && !beamedBassLedgerThird && staff.count == 2 && step == 11
                && (UpperLedgerChains.expandedFirstUpperLedger(page.gray, page.annotationGray, page.width, page.height, head,
                            localPitch[0], localGap)
                    || staff.index == 0 && UpperLedgerChains.pairedRaisedFirstUpperLedger(
                            page.gray, page.annotationGray, page.width, page.height, head, localPitch[0], localGap))) step = 10;
        if (!unpitched && staff.count == 2 && staff.index == 1 && step == 12
                && (LedgerShaftOwnership.pairedOpposedLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head, page.heads,
                        localPitch[0], localGap)
                    || !beamedBassLedgerFifth
                        && (LedgerShaftOwnership.pairedFilledBassLedgerSpace(page.gray, page.annotationGray,
                                page.width, page.height, head, localPitch[0], localGap)
                            || LedgerShaftOwnership.measuredFirstLedgerBassSpace(page.gray, page.annotationGray,
                                page.width, page.height, head, localPitch[0], localGap)))) step = 11;
        return true;
    }

    private boolean readStemAndBeams() {
        upperLedgerSpace = !unpitched && staff.count == 2 && staff.index == 0
                && (step == 11 || step == 12)
                && LedgerShaftOwnership.pairedSpaceAboveFirstLedger(page.gray, page.annotationGray, page.width, page.height, head, localPitch[0],
                        localGap);
        if (upperLedgerSpace) step = 11;
        if (midpointLedger && step == -6) step = -5;
        if (hookedStep != 0) step = hookedStep;
        if (hookedStep == 12) page.hookedHeads.put(head, physicalStaff.pitchGap);
        if (!unpitched && staff.count == 2 && staff.index == 0 && step == -3
                && AccidentalPitchCenters.pairedCenteredFirstLowerLedger(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap)) step = -2;
        if (!unpitched && staff.count == 2 && staff.index == 0 && step == -4
                && (LedgerShaftOwnership.stretchedFirstLedgerChordSpace(page.gray, page.annotationGray, page.width, page.height, head,
                                page.heads, localPitch[0], localGap)
                        || LedgerShaftOwnership.pairedFirstLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head,
                                page.heads, localPitch[0], localGap, measure.right() * page.width))) step = -3;
        if (!unpitched && staff.count == 2 && staff.index == 1 && step == -4
                && LedgerShaftOwnership.firstLowerLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap)) step = -3;
        if (!unpitched && staff.count == 1 && step == -6 && page.gray != page.annotationGray
                && sameRaster(page.gray, page.annotationGray)
                && LedgerShaftOwnership.octaveLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head, page.heads, localPitch[0], localGap))
            step = -5;
        if (!unpitched && staff.count == 2 && staff.index == 0 && step == -6 && sameRaster(page.gray, page.annotationGray)
                && LedgerShaftOwnership.pairedLowerLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head, localPitch[0], localGap, 2))
            step = -5;
        if (!unpitched && step == -2 && staff.count == 2 && staff.index == 1
                && page.ruledHalfChordColumns.containsKey(head)
                && BassLedgerEvidence.hollowBelowBassRule(page.gray, page.annotationGray, page.width, page.height, head, localPitch)) step = -1;
        rhythmStaff = BeamCountEvidence.beamStaffFrame(staff, headFrames.rhythm(), page.width, head.centerX());
        beamCount =
                unpitched
                        ? detectBeamCount(
                                page.beamLabels,
                                page.gray,
                                page.width,
                                page.height,
                                head,
                                rhythmStaff,
                                false,
                                false,
                                crossStem)
                        : PrintedPitchSteps.countBeamsOnOwnedStaff(
                                page.beamLabels,
                                page.gray,
                                page.width,
                                page.height,
                                page.paleChordRhythmHeads.getOrDefault(head, head),
                                rhythmStaff,
                                page.heads,
                                staff.count,
                                page.annotationGray,
                                recoveredHead);
        beamCount = StaffHeadAssignment.refineStemBeams(beamCount, unpitched, staff, rhythmStaff, pairedUpperLedgerStep,
                splitHalf, page.gray, page.annotationGray, page.width, page.height, head, page.heads, localGap);
        initialBeamCount = beamCount;
        if (!unpitched && !page.recoveredSingleBeamHeads.contains(head)
                && !page.recoveredFadedHeads.contains(head) && !page.recoveredFilledFragmentHeads.contains(head)
                && !page.roundedLedgerGraces.contains(head) && !page.accidentalGraces.contains(head)
                && !page.recoveredCreaseGraces.containsKey(head)
                && PhysicalStaffOwnership.unsupportedContinuationBeamHead(head, staff, rhythmStaff.pitchGap, beamCount,
                        page.gray, page.annotationGray, page.width, page.height)) return false;

        if (!unpitched
                && staff.count == 1
                && beamCount == 3
                && !page.backwardHookOwners.contains(head)
                && DetachedDotEvidence.detachedMarkAboveDoubleBeam(page.gray, page.width, page.height, head, page.heads, localGap))
            beamCount = 2;
        if (page.recoveredSingleBeamHeads.contains(head)) beamCount = Math.max(beamCount, 1);
        transportedBeamConsulted = !unpitched && beamCount < 2;
        beforeTransportedBeam = beamCount;
        if (transportedBeamConsulted)
            beamCount =
                    BeamCountEvidence.transportedPairedBeamCount(
                            page.gray, page.width, page.height, head, rhythmStaff, page.heads, beamCount);
        if (transportedBeamConsulted && beamCount < 2)
            beamCount =
                    OpposedBeamEvidence.barlineOpposedDoubleBeamCount(
                            page.gray,
                            page.width,
                            page.height,
                            head,
                            staff,
                            rhythmStaff,
                            page.staffs,
                            page.heads,
                            measure,
                            beamCount,
                            page.rawCourtesy);
        if (!unpitched && beamCount == 1 && staff.count == 1
                && RailJunctionHeads.doubleBeamOverPrintedRules(page.gray, page.annotationGray, page.width, page.height, head,
                        localPitch[0], localGap, page.heads, measure)) beamCount = 2;
        afterTransportedBeam = beamCount;
        if (!unpitched && beamCount == 1 && !page.recoveredSingleBeamHeads.contains(head)
                && (FadedBeamEvidence.bareRuleTerminatedStem(page.gray, page.width, page.height, head, rhythmStaff, page.heads)
                        || FadedBeamEvidence.bareQuarterBesideBarline(
                                page.gray, page.width, page.height, head, rhythmStaff, page.heads, measure)))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && !page.recoveredSingleBeamHeads.contains(head)
                && FadedBeamEvidence.isolatedHighStemOnStaffRules(page.labels, page.gray, page.width, page.height, head, rhythmStaff))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && staff.count == 2 && staff.index == 0
                && !page.recoveredSingleBeamHeads.contains(head)
                && FadedBeamEvidence.bareSplitRasterChordCap(page.gray, page.annotationGray, page.width, page.height, head, rhythmStaff, page.heads))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && staff.count == 2
                && FadedBeamEvidence.highQuarterTouchesUpperStaffBeam(page.gray, page.width, page.height, head, staff, page.heads, page.staffs))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && staff.count == 2 && staff.index == 1
                && step >= 12 && step <= 16 && step % 2 == 0
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && FadedBeamEvidence.bassQuarterBelowDetachedBeam(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, localGap))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && staff.count == 2 && staff.index == 1
                && step >= -2 && step <= 5
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && FadedBeamEvidence.openingBassOctaveQuarter(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, localGap, page.heads, measure))
            beamCount = 0;
        if (!unpitched && beamCount == 1 && !page.recoveredSingleBeamHeads.contains(head)
                && FadedBeamEvidence.stemEndsInClosedLetter(page.gray, page.width, page.height, head, localGap))
            beamCount = 0;
        if (!unpitched && beamCount == 2
                && FadedBeamEvidence.oneBeamOnStaffRule(page.beamLabels, page.gray, page.width, page.height, head, rhythmStaff, page.heads))
            beamCount = 1;
        if (!unpitched && beamCount == 0
                && OpposedBeamEvidence.longDownstemSingleBeam(page.gray, page.width, page.height, head, staff, page.staffs, page.heads))
            beamCount = 1;
        if (!unpitched && beamCount == 0 && step >= 14
                && SplitBeamRecovery.extendedLedgerFlag(page.beamLabels, page.gray, page.annotationGray, page.width, page.height, head,
                        rhythmStaff.top, rhythmStaff.gap))
            beamCount = 1;
        return true;
    }

    private void refineBeamCount() {
        if (!unpitched && beamCount == 0
                && OpposedBeamEvidence.longSameStaffBeamEndpoint(page.gray, page.width, page.height, head, rhythmStaff, page.heads, measure))
            beamCount = 1;
        if (!unpitched && beamCount == 0 && staff.count == 2 && staff.index == 0
                && OpposedBeamEvidence.sharedLongChordBeam(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, localGap, page.heads, measure))
            beamCount = 1;
        if (!unpitched && beamCount == 0 && staff.count == 1 && step >= 13 && step <= 16
                && OpposedBeamEvidence.terminalLedgerEighthPair(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, staff, page.heads, measure)) beamCount = 1;
        if (!unpitched && beamCount == 0 && staff.count == 1 && step >= 9 && step <= 11
                && OpposedBeamEvidence.inclinedOpeningEighth(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, staff.gap, page.heads, measure)) beamCount = 1;
        if (!unpitched && beamCount == 0
                && (staff.count == 2 && staff.index == 1 && step >= 12
                        || staff.count == 1 && step >= 13 && step <= 16)
                && OpposedBeamEvidence.inclinedLedgerSingleBeam(
                        page.beamLabels, page.gray, page.annotationGray, page.width, page.height, head, staff,
                        rhythmStaff, page.staffs, page.heads, measure))
            beamCount = 1;
        if (!unpitched
                && beamCount < 2
                && (page.closedBeamEndOwners.contains(head) || page.wideMergedRailOwners.contains(head)))
            beamCount = 2;
        if (!unpitched && beamCount == 0
                && OpposedBeamEvidence.wideInteriorSingleBeam(
                        page.beamLabels, page.gray, page.width, page.height, head, rhythmStaff, page.heads, staff.count,
                        measure))
            beamCount = 1;
        if (!unpitched && beamCount < 2 && page.shortDyadEndOwners.containsKey(head))
            beamCount = 2;
        if (!unpitched && beamCount == 1 && staff.count == 1 && physicalStaff != null
                && UpperLedgerEvidence.separatedTerminalOctaveRails(
                        page.gray, page.annotationGray, page.width, page.height, head, physicalStaff, page.heads))
            beamCount = 2;
        boolean beamedBassLedgerSpace = staff.index == 1 && step == 15 && beamCount == 3;
        float[] crossedLedgers = !unpitched && staff.count == 2
                        && (staff.index == 0 && step == 16 || beamedBassLedgerSpace)
                ? UpperLedgerChains.crossedThirdUpperLedgerSpace(page.gray, page.annotationGray, page.width, page.height,
                        head, localPitch[0], localGap, beamedBassLedgerSpace)
                : null;
        if (crossedLedgers != null) step = 15;
        tremolo = TremoloStrokeEvidence.tremoloStrokeCounts(page.gray, page.width, page.height, head, rhythmStaff, page.heads,
                crossedLedgers, staff.count >= 3 ? page.printedRuleStrokes : null);
        if (!unpitched && staff.count == 1 && beamCount == 1 && (step == -2 || step == -3)
                && ObservedStaffRuleFringe.bottomRuleOnShaft(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head.centerX(), head.centerY(), localBottom, localGap, tremolo)) {
            tremolo = new int[] {0, 0};
            // A displaced frame otherwise rounds directly, bypassing the printed ledger proof.
            if (step == -3 && displacedPhase != null
                    && LedgerPitchCorrection.staffLedgerStep(staff, page.gray, page.annotationGray, page.width, page.height, head, localBottom, localGap) == -2)
                step = -2;
        }
        if (!unpitched && tremolo.length == 6 && TremoloStrokeEvidence.strokeOnRuleOrCurve(page.labels, page.gray,
                page.annotationGray, page.width, page.height, head, staff, physicalStaff, localPitch[0], localGap,
                step, beamCount, tremolo)) tremolo = new int[] {0, 0};
        if (!unpitched && (beamCount > 0 || tremolo[0] > 0) && physicalStaff != null
                && !page.attachedTremolos.containsKey(head) && !page.flaggedTremolos.containsKey(head)
                && !page.detachedTremolos.containsKey(head) && !page.recoveredSingleBeamHeads.contains(head)
                && !page.shortDyadEndOwners.containsKey(head) && !page.backwardHookOwners.contains(head)) {
            if (TremoloStrokeEvidence.bareBeamOrCrossing(page.gray, page.annotationGray, page.width, page.height, head,
                    physicalStaff.bottom, localGap, beamCount, tremolo, staff, step, page.heads)) {
                beamCount = 0;
                tremolo = new int[] {0, 0};
            }
        }
        beamCount = Math.max(0, beamCount - tremolo[1]);
        if (!unpitched && page.backwardHookOwners.contains(head)) beamCount = 3;
        if (tremolo[0] > 0 || crossedLedgers != null && beamCount < 2)
            beamCount = TremoloStrokeEvidence.reconcileTremoloBeams(
                    page.gray, page.beamLabels, page.width, page.height, head, staff, beamCount, tremolo);
        if (page.flaggedTremolos.containsKey(head)) beamCount = 1;
        if (!unpitched
                && (beamCount == 1 || beamCount == 2 && staff.count >= 2)
                && tremolo[0] == 0
                && !page.flaggedTremolos.containsKey(head)
                && BeamCountEvidence.slurOwnsBeamLayer(page.beamLabels, page.gray, page.annotationGray, page.width, page.height, head, localGap,
                        staff.count, beamCount))
            beamCount--;
        if (!unpitched && beamCount > 0 && staff.count == 2 && staff.index == 1
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && tremolo[0] == 0
                && (BassLedgerEvidence.slurCrossesBareUpstem(page.gray, page.annotationGray, page.width, page.height, head, localGap, page.heads)
                        || beamCount == 1 && BassLedgerEvidence.paleUpstemUnderSlur(
                                page.beamLabels, page.gray, page.annotationGray, page.width, page.height, head, localGap, page.heads)))
            beamCount = 0;
        if (!unpitched && beamCount > 0 && staff.count == 2 && staff.index == 1
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && tremolo[0] == 0 && BassLedgerEvidence.slurCrossesBareUpstem(page.gray, page.annotationGray, page.width, page.height, head, localGap, page.heads))
            beamCount = 0;
        if (sharedFarStep != 0) beamCount = 2;
        if (fadedLedgerBeamPeer != null) {
            beamCount = 2;
            page.ownedDoubleBeamEnds.add(fadedLedgerBeamPeer);
            page.ownedDoubleBeamEnds.addAll(CrossedChordRecovery.fadedBassBeamStarts(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    head, fadedLedgerBeamPeer, physicalStaff, staff, page.staffs, page.heads, measure));
        }
        // Keep the measured single rail at the owned start when removing masks changes the
        // semantic beam count.
        if (!unpitched && beamCount == 2 && page.clippedSingleRailStarts.contains(head))
            beamCount = 1;
        if (!unpitched && beamCount == 0 && page.risingCapOwners.contains(head)) beamCount = 1;
        if (!unpitched && staff.count == 1 && beamCount == 1 && tremolo[0] == 0
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && !page.clippedSingleRailStarts.contains(head) && !page.risingCapOwners.contains(head)
                && head.centerY() >= localPitch[0] - localGap * 4.35f
                && head.centerY() <= localPitch[0] + localGap * .9f
                && FadedBeamEvidence.barePrintedQuarterShaft(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, localGap, localPitch[0], measure.left() * page.width))
            beamCount = 0;
        if (!unpitched && beamCount == 0 && staff.count == 2 && staff.index == 1
                && tremolo[0] == 0
                && SplitBeamRecovery.upFlagBelowBorrowedStaffRule(page.labels, page.gray, page.annotationGray, page.width, page.height, head, localGap))
            beamCount = 1;
        finiteCapFilled = page.finiteCapFilledHeads.get(head) == staff;
    }

    private boolean readPrintedValue() {
        admissions = new ArrayList<String>();
        printedValue =
                PrintedNoteValues.detectPrintedValue(
                        page.labels, page.gray, page.width, page.height, head, staff.gap, beamCount, page.heads,
                        page.annotationGray);
        if (!unpitched && printedValue.exit() == PrintedValueExit.OPEN_WITHOUT_STEM_WHOLE
                && (step < -3 || step > 11)
                && head.maxX() - head.minX() + 1 <= localGap * .82f
                && head.maxY() - head.minY() + 1 <= localGap * .72f
                && PrintedNoteValues.hasTallOpenGlyphFragment(page.gray, page.width, page.height, head, localGap)
                && (page.annotationGray == page.gray
                        || PrintedNoteValues.hasTallOpenGlyphFragment(page.annotationGray, page.width, page.height, head, localGap)))
            return false;
        if (!unpitched && printedValue.exit() == PrintedValueExit.OPEN_WITHOUT_STEM_WHOLE
                && LedgerSpaceOwnership.tripleFlagWholePocket(page.gray, page.annotationGray, page.width, page.height, head, page.heads, localGap))
            return false;
        if (!unpitched && printedValue.exit() == PrintedValueExit.OPEN_WITH_STEM_HALF
                && LedgerSpaceOwnership.doubleFlagChordPocket(page.gray, page.annotationGray, page.width, page.height, head, page.heads, localGap))
            return false;
        page.printedValueRoutes.put(head, printedValue);
        provedHalfShaft = page.unlabelledHalfShafts.getOrDefault(head, 0);
        if (splitHalf) {
            if (UpperLedgerEvidence.dividedHalfCrossing(page.gray, page.annotationGray, page.width, page.height, head, tremolo))
                tremolo = new int[]{0, 0};
            beamCount = 0;
            provedHalfShaft = -1;
            admissions.add("DIVIDED_LEDGER_HALF");
        }
        if (hollowThirdStep != 0) {
            beamCount = 0;
            provedHalfShaft = 1;
            admissions.add("HOLLOW_LEDGER_THIRD");
        }
        if (!unpitched && page.compactBassHalfSeconds.contains(head)) {
            beamCount = 0;
            provedHalfShaft = -1;
            admissions.add("COMPACT_BASS_HOLLOW_SECOND");
        }
        if (!unpitched && provedHalfShaft == 0 && beamCount == 0
                && printedValue.exit() == PrintedValueExit.OPAQUE_DEFAULT_QUARTER
                && HollowHeadEvidence.clippedHollowDownstem(page.gray, page.annotationGray, page.width, page.height, head, staff.gap)) {
            provedHalfShaft = -1;
            admissions.add("FRAGMENTED_HOLLOW_BODY_WITH_ATTACHED_DOWNSHAFT");
        }
        unbeamedDuration = !unpitched && beamCount == 0 && provedHalfShaft != 0
                ? ScoreNoteEvent.DURATION_HALF : printedValue.value();
        if (!unpitched
                && beamCount == 3
                && HollowHeadEvidence.terminalBassHalfChordMember(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, measure, page.heads)) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            admissions.add("TERMINAL_BASS_HOLLOW_CHORD_MEMBER");
        }
        harmonicShaft = 0;
        if (!unpitched && beamCount == 0
                && unbeamedDuration == ScoreNoteEvent.DURATION_WHOLE
                && printedValue.exit() == PrintedValueExit.OPEN_WITHOUT_STEM_WHOLE) {
            harmonicShaft = PrintedNoteValues.openDiamondPairShaft(
                    page.labels, page.gray, page.width, page.height, head, page.symbolComponents, localGap);
        }
        if (headFrames.innerClosing() && beamCount == 0 && unbeamedDuration < ScoreNoteEvent.DURATION_HALF
                && (step & 1) == 0
                && PrintedPitchSteps.displacedRuledHalf(page.labels, page.gray, page.annotationGray, page.width, page.height, head,
                        localBottom - step * localGap * .5f, localGap, measure.right() * page.width)) {
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            admissions.add("OPEN_CENTER_SPLIT_BY_DISPLACED_STAFF");
        }
        if (finiteCapFilled) unbeamedDuration = beamCount > 0 ? 0f : 1f;
        hollowSlope =
                rhythmStaff.pitchTrack == null
                        ? 0
                        : (rhythmStaff.pitchTrack.at(head.centerX() + localGap)[0]
                                        - rhythmStaff.pitchTrack.at(head.centerX())[0])
                                / localGap;
        if (unbeamedDuration < ScoreNoteEvent.DURATION_HALF
                && !unpitched
                && !finiteCapFilled
                && !(beamCount > 0
                        && CompactFilledHeadCore.isFilled(
                                page.labels,
                                page.gray,
                                page.width,
                                page.height,
                                head.minX(),
                                head.minY(),
                                head.maxX(),
                                head.maxY(),
                                head.centerX(),
                                head.centerY(),
                                localGap))
                && ClosedWrittenHeadPocket.proved(
                        page.gray,
                        page.width,
                        page.height,
                        head.minX(),
                        head.minY(),
                        head.maxX(),
                        head.maxY(),
                        head.centerX(),
                        head.centerY(),
                        localGap,
                        hollowSlope)
                // A gray-filled core with local rails, or a completely owned ordinary
                // beam group, contradicts a relative-contrast pocket.
                && !(beamCount >= 2
                                && PaleFilledHeadCore.isFilled(
                                        page.gray,
                                        page.width,
                                        page.height,
                                        head.minX(),
                                        head.minY(),
                                        head.maxX(),
                                        head.maxY(),
                                        head.centerX(),
                                        head.centerY(),
                                        localGap)
                                && BeamCountEvidence.pairedPrintedRails(
                                        page.gray,
                                        page.width,
                                        page.height,
                                        head,
                                        rhythmStaff,
                                        page.heads,
                                        beamCount)
                        || initialBeamCount == 2
                                && beamCount == 2
                                && BeamCountEvidence.completeJunctionOwnedDoubleRails(
                                        page.labels,
                                        page.gray,
                                        page.width,
                                        page.height,
                                        head,
                                        rhythmStaff,
                                        page.heads,
                                        page.staffs,
                                        page.measures,
                                        measureIndex,
                                        page.pairedRailHeads,
                                        page.attachedTremolos,
                                        page.detachedTremolos,
                                        page.printedEndpointPremises,
                                        page.pairedProbe,
                                        page.pairedComponents,
                                        page.pairedRoster))) {
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            admissions.add("CLOSED_WRITTEN_POCKET_HALF_OVERRIDE");
        }
        return true;
    }

    private boolean resolveDuration() {
        if (page.recoveredPaleChordHeads.contains(head)
                || page.recoveredFilledFragmentHeads.contains(head))
            unbeamedDuration = beamCount == 0 ? 1f : 0f;
        if (page.detachedTremolos.containsKey(head))
            unbeamedDuration = ScoreNoteEvent.DURATION_WHOLE;
        if (page.attachedTremolos.containsKey(head)) unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
        if (page.recoveredCreaseGraces.containsKey(head)) {
            beamCount = page.recoveredCreaseGraces.get(head);
            unbeamedDuration = 0;
        }
        if (page.recoveredBeamCapGraces.contains(head)) {
            beamCount = 2;
            unbeamedDuration = 0;
        }
        // Beamed notes cannot have open heads. If a staff line, slur, or artwork edge near
        // an open half/whole head looked like a beam, retain the notehead's stronger direct
        // evidence instead of collapsing the sustained passage into eighths/sixteenths.
        if (unpitched) unbeamedDuration = beamCount == 0 ? ScoreNoteEvent.DURATION_QUARTER : 0f;
        // Beamed notes cannot have open heads. If a staff line, slur, or artwork edge near
        // an open half/whole head looked like a beam, retain the notehead's stronger direct
        // evidence instead of collapsing the sustained passage into eighths/sixteenths.
        if (!unpitched && staff.count == 2 && staff.index == 1 && step <= -3
                && beamCount == 1 && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && LedgerLineEvidence.detachedBassHalf(page.gray, page.annotationGray, page.width, page.height, head, localGap)) {
            beamCount = 0;
            provedHalfShaft = -1;
        }
        // A compact faded head can retain a false white pocket. Require its own
        // complete rooted hook before overriding sustained-head priority.
        if (page.gray != null
                && beamCount == 1
                && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && head.maxX() - head.minX() + 1 <= localGap * 1.3f
                && head.maxY() - head.minY() + 1 <= localGap * .9f) {
            int[] ownedFlagStem = attachedRawStem(page.gray, page.width, page.height, head, localGap);
            if (ownedFlagStem != null
                    && SplitBeamRecovery.ownsFlagBesideSustainedHead(
                            page.labels, page.gray, page.width, page.height, head, localGap, hollowSlope,
                            unbeamedDuration, ownedFlagStem)) {
                unbeamedDuration = 0;
            }
        }
        // Independently owned flag geometry can disprove a sustained fallback even
        // when the semantic stem was missed. Opposing shafts keep their voice ownership.
        if (page.gray != null
                && beamCount == 1
                && (unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                        || unbeamedDuration == ScoreNoteEvent.DURATION_WHOLE)
                && !page.attachedTremolos.containsKey(head)
                && !page.detachedTremolos.containsKey(head)) {
            int[] ownedFlagStem = attachedRawStem(page.gray, page.width, page.height, head, localGap);
            int[] upFlagOwner = SingleShaftChords.directionalVoiceShaft(page.gray, page.width, page.height, head, localGap, -1);
            int[] downFlagOwner = SingleShaftChords.directionalVoiceShaft(page.gray, page.width, page.height, head, localGap, 1);
            int[] soleFlagDirection =
                    upFlagOwner == null
                            ? downFlagOwner
                            : downFlagOwner == null ? upFlagOwner : null;
            if (ownedFlagStem != null
                    && soleFlagDirection != null
                    && java.util.Arrays.equals(ownedFlagStem, soleFlagDirection)
                    && SplitBeamRecovery.ownsFlagBesideSustainedHead(
                            page.labels, page.gray, page.width, page.height, head, localGap, hollowSlope,
                            unbeamedDuration, ownedFlagStem)) {
                unbeamedDuration = 0;
            }
        }
        // A compact faded fill can mimic a hollow counter. Its shaded center and
        // two independently attached shafts joined by complete rails must agree.
        if (beamCount >= 2
                && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && CompactPaleHeadCore.proved(
                        page.gray,
                        page.width,
                        page.height,
                        head.minX(),
                        head.minY(),
                        head.maxX(),
                        head.maxY(),
                        head.centerX(),
                        head.centerY(),
                        localGap)
                && BeamCountEvidence.pairedPrintedRails(page.gray, page.width, page.height, head, rhythmStaff, page.heads, beamCount))
            unbeamedDuration = 0;
        if (beamCount > 0
                && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && BeamCountEvidence.filledSinglePrintedRail(
                        page.labels, page.gray, page.width, page.height, head, rhythmStaff, page.heads)) {
            beamCount = 1;
            unbeamedDuration = 0;
        }
        // Independently owned ordinary beams can resolve an open detector HALF.
        // Preserve its detector receipt and record the structural caller recovery.
        if (!unpitched
                && initialBeamCount == 2
                && beamCount == 2
                && printedValue.exit() == PrintedValueExit.OPEN_WITH_STEM_HALF
                && printedValue.value() == ScoreNoteEvent.DURATION_HALF
                && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && BeamCountEvidence.completeJunctionOwnedDoubleRails(
                        page.labels,
                        page.gray,
                        page.width,
                        page.height,
                        head,
                        rhythmStaff,
                        page.heads,
                        page.staffs,
                        page.measures,
                        measureIndex,
                        page.pairedRailHeads,
                        page.attachedTremolos,
                        page.detachedTremolos,
                        page.printedEndpointPremises,
                        page.pairedProbe,
                        page.pairedComponents,
                        page.pairedRoster)) {
            unbeamedDuration = 0;
            admissions.add("COMPLETE_OWNED_ORDINARY_BEAM_VALUE_OVERRIDE");
        }
        if (harmonicShaft != 0 && unbeamedDuration == ScoreNoteEvent.DURATION_WHOLE) {
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("SHARED_SHAFT_AND_TWO_DIAMONDS_PROVE_QUARTER");
        }
        if (unbeamedDuration >= ScoreNoteEvent.DURATION_HALF) beamCount = 0;
        Component dotAnchor =
                unbeamedDuration == ScoreNoteEvent.DURATION_WHOLE
                        ? OpposedStemTips.wholeChordDotAnchor(
                                page.labels, page.gray, page.width, page.height, head, page.heads, staff.gap)
                        : unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                                ? LedgerPitchCorrection.lineDotAnchor(OpposedStemTips.halfChordDotAnchor(
                                        page.labels, page.gray, page.width, page.height, head, page.heads, staff.gap),
                                        head, step, page.gray, page.annotationGray, page.width, page.height, localGap)
                                : head;
        float dotGap =
                (staff.printedPhase || staff.printedSlope || staff.pitchTrack != null)
                        ? localGap
                        : staff.gap;
        if (!unpitched && position < 0f && beamCount == 0
                && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && LeftOfPrintedStaffArtwork.proves(page.gray, page.width, page.height,
                        head.minX(), head.maxX(), head.minY(), head.maxY(),
                        rhythmStaff.top, localGap, 158)
                && (page.annotationGray == null || page.annotationGray == page.gray
                        || LeftOfPrintedStaffArtwork.proves(page.annotationGray, page.width, page.height,
                                head.minX(), head.maxX(), head.minY(), head.maxY(),
                                rhythmStaff.top, localGap, 170))
                && attachedRawStem(page.gray, page.width, page.height, head, localGap) == null)
            return false;
        List<Component> dotExclusions = page.accidentalInk;
        var compactChord = page.compactChords.get(head);
        if (compactChord != null) {
            var bows = DotRestOwnership.compactChordDotBows(page.symbolComponents, page.labels, page.gray, page.width, dotAnchor, dotGap);
            if (!bows.isEmpty()) {
                dotExclusions = new ArrayList<>(page.accidentalInk);
                dotExclusions.addAll(bows);
                if (head == compactChord.heads().get(1)) page.compactMiddleBows.put(head, bows);
            }
        }
        augmentationDots =
                AugmentationDotCount.countAugmentationDots(
                        page.dotCandidates,
                        dotAnchor,
                        dotGap,
                        page.gray,
                        page.width,
                        page.height,
                        unbeamedDuration >= ScoreNoteEvent.DURATION_HALF,
                        dotExclusions,
                        page.heads,
                        unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                                ? hollowSlope
                                : Float.NaN,
                        rhythmStaff.pitchTrack,
                        page.printedPortatoOwners,
                        beamCount == 1 && unbeamedDuration == 0 ? page.dotAccidentalSource : null,
                        beamCount == 2 && unbeamedDuration == 0 ? page.dotAccidentalSource : null,
                        beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                                ? page.annotationGray : null,
                        beamCount == 3 && unbeamedDuration == 0 ? page.annotationGray : null);
        if (!unpitched && staff.count == 1 && beamCount == 0 && augmentationDots == 1
                && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && OpposedBeamEvidence.gradualBeamCrossingBottomRule(page.gray, page.annotationGray, page.width, page.height,
                        head, rhythmStaff, page.heads, measure)) {
            beamCount = 1;
            unbeamedDuration = 0;
        }
        if (!unpitched && beamCount == 2 && augmentationDots == 1 && unbeamedDuration == 0
                && BeamCountEvidence.detachedSecondaryHook(page.labels, page.gray, page.annotationGray, page.width, page.height, head, page.heads, localGap))
            beamCount = 1;
        if (augmentationDots > 0
                && beamCount > 0
                && FilledHeadContours.hasHollowUnisonToRight(page.labels, page.gray, page.width, page.height, head, page.heads, staff.gap))
            augmentationDots = 0;
        if (!unpitched
                && augmentationDots > 0
                && beamCount == 2
                && !page.wideMergedRailOwners.contains(head)
                && FadedBeamEvidence.onlyNeighborOwnsBeamHook(page.gray, page.width, page.height, head, page.heads, localGap)) {
            beamCount = 1;
            admissions.add("UNJOINED_NEIGHBOR_BEAM_HOOK");
        }
        if (!unpitched && staff.count == 2 && staff.index == 0 && beamCount == 1
                && unbeamedDuration == 0 && augmentationDots == 0) {
            int dottedPair = FadedBeamEvidence.paleDottedOpeningPair(page.gray, page.annotationGray, page.width, page.height, head,
                    page.heads, measure, localGap);
            if (dottedPair == 1) augmentationDots = 1;
            if (dottedPair == 2 || FadedBeamEvidence.terminalPairedFlags(
                    page.gray, page.annotationGray, page.width, page.height, head, measure, localGap)) beamCount = 2;
        }
        if (!unpitched && page.closedQuartetOwners.contains(head)) {
            beamCount = 2;
            unbeamedDuration = 0;
            admissions.add("CLOSED_DOUBLE_BEAM_QUARTET");
        }
        return true;
    }

    private boolean recordValueEvidence() {
        if (!unpitched && page.closedEighthOwners.contains(head)) {
            beamCount = 1;
            unbeamedDuration = 0;
            admissions.add("CLOSED_SINGLE_BEAM_PAIR");
        }
        if (page.paleChordRhythmHeads.getOrDefault(head, head) != head)
            admissions.add("BORROWED_CHORD_RHYTHM_HEAD");
        if (page.recoveredSingleBeamHeads.contains(head))
            admissions.add("RECOVERED_SINGLE_BEAM_ADMISSION");
        if (transportedBeamConsulted) admissions.add("TRANSPORTED_PAIRED_BEAM_PATH_CONSULTED");
        if (transportedBeamConsulted && beforeTransportedBeam != afterTransportedBeam)
            admissions.add("TRANSPORTED_PAIRED_BEAM_POSITIVE_ADMISSION");
        if (initialBeamCount != printedValue.inputBeamCount())
            admissions.add("RECOVERED_TRANSPORTED_OR_TREMOLO_BEAM_ADJUSTMENT");
        if (finiteCapFilled) admissions.add("FINITE_CAP_FILLED_OVERRIDE");
        if (page.recoveredPaleChordHeads.contains(head))
            admissions.add("RECOVERED_PALE_CHORD_OVERRIDE");
        if (page.recoveredFilledFragmentHeads.contains(head))
            admissions.add("RECOVERED_FILLED_FRAGMENT_OVERRIDE");
        if (page.detachedTremolos.containsKey(head))
            admissions.add("DETACHED_TREMOLO_WHOLE_OVERRIDE");
        if (page.attachedTremolos.containsKey(head))
            admissions.add("ATTACHED_TREMOLO_HALF_OVERRIDE");
        if (page.recoveredCreaseGraces.containsKey(head))
            admissions.add("RECOVERED_CREASE_GRACE_OVERRIDE");
        if (page.recoveredBeamCapGraces.contains(head))
            admissions.add("RECOVERED_BEAM_CAP_GRACE_OVERRIDE");
        if (unpitched) admissions.add("UNPITCHED_OVERRIDE");
        if (Float.floatToIntBits(unbeamedDuration) != Float.floatToIntBits(printedValue.value())
                || beamCount != printedValue.inputBeamCount())
            admissions.add("POST_DETECTOR_VALUE_OR_BEAM_CHANGED");
        if (interruptedTripleBass) admissions.add("OWNED_INTERRUPTED_HIGH_BASS_TRIPLE");
        page.printedValueAdmissions.put(head, List.copyOf(admissions));
        page.printedValueRoutes.put(
                head, printedValue.withCallerState(unbeamedDuration, beamCount, admissions));
        // A numeric default quarter carries no affirmative physical head proof.
        // Revise that one unverified admission only after a complete exact-source
        // slur/staff/AA explanation and all independent head KEEP obligations.
        if (!unpitched
                && !page.recoveredFadedHeads.contains(head)
                && !page.recoveredShadedChordHeads.contains(head)
                && !page.recoveredPaleChordHeads.contains(head)
                && !page.recoveredFilledFragmentHeads.contains(head)
                && !page.recoveredCreaseGraces.containsKey(head)
                && !page.recoveredBeamCapGraces.contains(head)
                && PrintedNoteValues.completeDefaultQuarterSlur(
                        page.memberCollector,
                        page.labels,
                        page.gray,
                        page.width,
                        page.height,
                        head,
                        staff,
                        page.heads,
                        printedValue,
                        admissions)) return false;

        if (!unpitched && beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && printedValue.reachedOpaqueDefaultQuarter()
                && OrnamentHeadExclusions.unsupportedDefaultQuarter(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, staff, localGap)) return false;

        accidentalGap =
                page.accidentalGraces.contains(head) ? localPitch[1] * .65f : localPitch[1];
        if (!unpitched && staff.count == 2 && staff.index == 0 && step == -4 && beamCount == 2
                && LedgerShaftOwnership.opposedFirstLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head, page.heads,
                        localPitch[0], localGap)) step = -3;
        writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        return true;
    }

    private void readWrittenAccidental() {
        if (!unpitched) {
            chooseSign();
            resolveLedgerSigns();
            resolveChordSigns();
            resolveCourtesySigns();
        }
    }

    private void chooseSign() {
        writtenChoice =
                AccidentalOwnership.chooseWrittenAccidental(
                        page.labels,
                        page.width,
                        page.height,
                        page.localAccidentals,
                        head,
                        accidentalGap,
                        page.heads,
                        page.gray,
                        page.accidentalFragments, page.annotationGray);
        writtenChoice = ClefFrameEvidence.reviewWrittenAccidental(writtenChoice, head, staff, accidentalGap,
                measureIndex, page.measures, page.width, page.height, page.initialKeys, page.accidentalCandidates,
                page.headerGlyphs, page.labels, page.gray, page.annotationGray, beamCount, step);
        crossCandidates = page.localAccidentals;
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component glyph
                && (glyph.maxX()-glyph.minX()+1<=.63f*accidentalGap
                        && glyph.maxY()-glyph.minY()+1>=2.7f*accidentalGap
                        && ChordAccidentalEvidence.openingRail(page.gray,page.annotationGray,page.width,page.height,glyph.centerX(),
                                measure.left()*page.width,localPitch[0],accidentalGap)
                    || ChordAccidentalEvidence.priorStemOwnsFlatShapedFlag(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, glyph, head, page.heads, accidentalGap)
                    || ChordAccidentalEvidence.priorHeadOwnsFingeringOne(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap, measure))) {
            crossCandidates = page.localAccidentals.stream().filter(c -> !c.component().equals(glyph)).toList();
            writtenChoice = AccidentalOwnership.chooseWrittenAccidental(page.labels, page.width, page.height,
                    crossCandidates, head, accidentalGap, page.heads, page.gray, page.accidentalFragments);
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                && writtenChoice.glyph() instanceof Component glyph
                && ChordAccidentalEvidence.priorHeadOwnsDetachedThree(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap)) {
            crossCandidates = crossCandidates.stream()
                    .filter(c -> !StackedAccidentalEvidence.overlappingAccidentalComponent(c.component(), glyph))
                    .toList();
            writtenChoice = AccidentalOwnership.chooseWrittenAccidental(page.labels, page.width, page.height,
                    crossCandidates, head, accidentalGap, page.heads, page.gray, page.accidentalFragments);
        }
        if (staff.count == 2 && staff.index == 1
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP && !writtenChoice.ambiguous()
                        || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                && writtenChoice.ambiguous())
                && writtenChoice.glyph() instanceof Component glyph
                && AccidentalRailEvidence.thinNaturalAtUpperLedger(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap, localBottom, step)) {
            page.sourceProvedNaturals.put(head, glyph);
            writtenChoice = new WrittenAccidentalChoice(
                    ScoreNoteEvent.ACCIDENTAL_NATURAL, glyph, head, 1, 1, false);
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && !writtenChoice.ambiguous()
                && writtenChoice.glyph() instanceof Component glyph
                && (AccidentalOwnership.printedNaturalOnUpperLedger(
                        page.gray, page.width, page.height, glyph, head, accidentalGap, localBottom)
                    || AccidentalRailEvidence.naturalAtStackedHead(page.labels, page.gray, page.annotationGray, page.width, page.height,
                            glyph, head, page.heads, page.localAccidentals, accidentalGap)
                    || NaturalSignEvidence.naturalBetweenContinuedRules(
                             page.gray, page.annotationGray, page.width, page.height, glyph, head, accidentalGap)
                     || staff.count == 1 && beamCount == 2
                             && AccidentalOwnership.naturalClippedAtHarmonicStem(page.labels, page.gray, page.annotationGray,
                                     page.width, page.height, glyph, head, accidentalGap))) {
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (staff.count == 2 && staff.index == 0 && beamCount == 0
                && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && writtenChoice.glyph() instanceof Component glyph) {
            var natural = AccidentalRailEvidence.detachedFootNaturalInTrebleThird(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    glyph, head, page.heads, page.localAccidentals, accidentalGap);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_NATURAL, natural, head, 1, 1, false);
            }
        }
        if (staff.count == 1 && !page.accidentalGraces.contains(head)
                && writtenChoice.glyph() instanceof Component glyph) {
            boolean fragmentIsNatural = (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                    && writtenChoice.ambiguous()
                    && NaturalSignEvidence.ownedContinuedNatural(page.gray, page.annotationGray, page.width, page.height,
                            glyph, head, page.heads, accidentalGap);
            boolean joinedNatural = writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && !writtenChoice.ambiguous() && beamCount >= 2
                    && head.centerY() > staff.top && head.centerY() < staff.bottom
                    && NaturalSignEvidence.staffJoinedNatural(page.gray, page.annotationGray, page.width, page.height,
                            glyph, head, page.heads, accidentalGap);
            if (fragmentIsNatural || joinedNatural) {
                Component sourceCore = joinedNatural
                        ? NaturalSignEvidence.exactInnerNaturalCore(page.clefOrKeyComponents, glyph, accidentalGap) : glyph;
                if (sourceCore != null) page.sourceProvedNaturals.put(head, sourceCore);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        sourceCore != null ? sourceCore : glyph, head, 1, 1, false);
            } else if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && NaturalSignEvidence.priorHeadOwnsFusedNatural(page.gray, page.annotationGray, page.width, page.height,
                            glyph, head, page.heads, page.localAccidentals, accidentalGap)) {
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, null, head, 0, 0, false);
            }
        }
        if (staff.count == 1 && !page.accidentalGraces.contains(head)
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component upper) {
            Component natural = NaturalSignEvidence.splitNaturalOnContinuedStaff(page.gray, page.annotationGray, page.width, page.height,
                    upper, head, page.heads, page.localAccidentals, accidentalGap);
            if (natural != null) {
                // Keep the original upper component as the source anchor for the proved whole sign.
                page.sourceProvedNaturals.put(head, upper);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (staff.count == 2 && staff.index == 1 && step == 8
                && !writtenChoice.ambiguous()
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.topChordNaturalWithDetachedFoot(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, page.localAccidentals, accidentalGap)) {
            page.sourceProvedNaturals.put(head, glyph);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (staff.count == 2 && beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && step > 0 && step < 8 && (step & 1) != 0 && !writtenChoice.ambiguous()
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.paleNaturalInUnbeamedChord(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap)) {
            page.sourceProvedNaturals.put(head, glyph);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (staff.count == 2 && beamCount >= 2 && !writtenChoice.ambiguous()
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && writtenChoice.glyph() instanceof Component split
                && NaturalSignEvidence.splitPaleNatural(page.gray, page.annotationGray, page.width, page.height,
                        split, head, page.heads, accidentalGap)) {
            page.sourceProvedNaturals.put(head, split);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (!writtenChoice.ambiguous() && beamCount >= 2
                && step > 0 && step < 8 && (step & 1) != 0
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.narrowNaturalInStaffSpace(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap)) {
            page.sourceProvedNaturals.put(head, glyph);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        priorFingerOwnsFlat = writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.detachedPriorFingeringLooksLikeFlat(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, glyph, head, accidentalGap, staff, page.staffs, page.heads);
        priorTouchOwnsFlat = writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component glyph
                && staff.count == 1 && beamCount >= 2 && !page.accidentalGraces.contains(head)
                && ChordAccidentalEvidence.priorHarmonicTouchOwnsFlat(page.labels, page.gray, page.annotationGray,
                        page.width, page.height, glyph, head, page.heads, accidentalGap);
        if (priorFingerOwnsFlat || priorTouchOwnsFlat) {
            writtenChoice = new WrittenAccidentalChoice(
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, null, head, 0, 0, false);
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !writtenChoice.ambiguous() && staff.count == 1 && beamCount >= 2
                && !page.accidentalGraces.contains(head)) {
            var joinedNatural = WrittenAccidentalSelection.naturalBelowJoinedHarmonicTouch(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, head, accidentalGap, page.clefOrKeyComponents);
            if (joinedNatural != null)
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_NATURAL, joinedNatural, head, 1, 1, false);
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component glyph) {
            var original = DoubleSharpEvidence.originalNaturalCore(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    glyph, head, accidentalGap, page.accidentalFragments.get(glyph));
            if (original != null)
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        original, head, writtenChoice.glyphAlternatives(),
                        writtenChoice.headAlternatives(), false);
        }
        boolean joinedLedgerCross = staff.count == 2 && staff.index == 0 && step == -2;
        if (beamCount == 2 && (staff.count == 1 && step >= 13 || joinedLedgerCross)
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP)) {
            var cross = ChordAccidentalEvidence.isolatedWrittenDoubleSharp(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    page.localAccidentals, head, page.heads, accidentalGap, joinedLedgerCross);
            if (cross != null) {
                page.staffBoundCrosses.add(new AccidentalCandidate(cross, OmrMeasurePostProcessor.SYMBOL));
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP, cross, head, 1, 1, false);
            }
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component rightFlat
                && AccidentalPitchCenters.adjacentFlatBelongsToSameHead(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        page.localAccidentals, rightFlat, head, page.heads, accidentalGap)) {
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT);
        }
    }

    private void resolveLedgerSigns() {
        if (!writtenChoice.ambiguous() && step >= 10 && (step & 1) == 0
                && !page.accidentalGraces.contains(head)
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP)) {
            Component cancellation = AccidentalRailEvidence.naturalJoinedToUpperLedger(
                    page.labels, page.gray, page.annotationGray, page.width, page.height, page.localAccidentals, head, accidentalGap);
            if (cancellation != null) {
                page.sourceProvedNaturals.put(head, cancellation);
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_NATURAL, cancellation, head, 1, 1, false);
            }
        }
        Component openingFlat = page.openingChordFlats.get(head);
        if (openingFlat != null && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
            writtenChoice = new WrittenAccidentalChoice(
                    ScoreNoteEvent.ACCIDENTAL_FLAT, openingFlat, head, 1, 1, false);
        if (bassSpaceHead && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_FLAT, bassSpaceFlat, head, 1, 1, false);
        }
        if (beamCount == 2 && step <= -4 && !page.accidentalGraces.contains(head)
                && !writtenChoice.ambiguous()
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            Component sharp = WrittenAccidentalSelection.nearLedgerSharpAtCurve(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    page.originalAccidentalGlyphs, head, page.heads, accidentalGap);
            if (sharp != null)
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_SHARP, sharp, head, 1, 1, false);
        }
        boolean compactNatural = staff.count == 2 && staff.index == 0 && beamCount == 1
                && step > 0 && step < 8 && (step & 1) != 0
                && !page.accidentalGraces.contains(head);
        boolean fullNaturalOnLine = staff.count == 2 && staff.index == 0
                && step > 0 && step < 8 && (step & 1) == 0;
        boolean oneBeamFlatOnLine = fullNaturalOnLine && beamCount == 1
                && !page.accidentalGraces.contains(head)
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT;
        if ((compactNatural || fullNaturalOnLine && beamCount == 2 || oneBeamFlatOnLine)
                && !writtenChoice.ambiguous()
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || !compactNatural && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        || oneBeamFlatOnLine)) {
            Component natural = NaturalSignEvidence.naturalCrossedByStaffLines(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, page.localAccidentals, accidentalGap, compactNatural);
            if (natural != null && (writtenChoice.glyph() == null || writtenChoice.glyph() == natural)) {
                if (compactNatural || oneBeamFlatOnLine) page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (staff.count == 2 && staff.index == 1 && step >= 11 && step <= 14
                && beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.splitNaturalBeforeBassThird(page.gray, page.annotationGray, page.width, page.height,
                        glyph, head, page.heads, accidentalGap)) {
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
            page.sourceProvedNaturals.put(head, glyph);
        }
        if (staff.count == 2 && staff.index == 0 && step > 0 && step < 8 && (step & 1) != 0
                && !writtenChoice.ambiguous() && !page.accidentalGraces.contains(head)
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            Component natural = NaturalSignEvidence.shortStaffSpaceNatural(
                    page.gray, page.annotationGray, page.width, page.height, head, page.heads, page.localAccidentals, accidentalGap);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        boolean bassSpaceNatural = staff.index == 1 && beamCount == 1 && (step & 1) != 0
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        boolean upperLedgerNatural = staff.index == 0 && step >= 10 && step <= 14
                && (step & 1) == 0 && beamCount >= 1 && beamCount <= 2
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        boolean withinStaffNatural = step >= 1 && step <= 7
                && (staff.index == 0 && beamCount == 2 || bassSpaceNatural);
        if (staff.count == 2 && (withinStaffNatural || upperLedgerNatural)
                && !page.accidentalGraces.contains(head) && !writtenChoice.ambiguous()
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                        || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) {
            Component seed = writtenChoice.glyph() instanceof Component glyph ? glyph : null;
            Component natural = NaturalSignEvidence.naturalInBeamedStaffPair(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, page.localAccidentals, seed, accidentalGap, bassSpaceNatural);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (fullNaturalOnLine && (beamCount == 1 || beamCount == 2)
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !writtenChoice.ambiguous() && !page.accidentalGraces.contains(head)) {
            Component natural = NaturalSignEvidence.naturalWithDetachedSpines(
                    page.gray, page.annotationGray, page.width, page.height, head, page.heads, page.localAccidentals, accidentalGap);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (fullNaturalOnLine && (beamCount == 1 || beamCount == 2)
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                && !writtenChoice.ambiguous() && !page.accidentalGraces.contains(head)
                && writtenChoice.glyph() instanceof Component glyph
                && NaturalSignEvidence.naturalWithClippedLowerStem(
                        page.gray, page.annotationGray, page.width, page.height, glyph, head, page.heads, accidentalGap)) {
            page.sourceProvedNaturals.put(head, glyph);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (fullNaturalOnLine && beamCount == 2
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !writtenChoice.ambiguous() && !page.accidentalGraces.contains(head)) {
            Component natural = NaturalSignEvidence.naturalWithSplitBars(
                    page.gray, page.annotationGray, page.width, page.height, head, page.heads, page.localAccidentals, accidentalGap);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (staff.count == 2 && beamCount >= 1 && beamCount <= 2 && step >= 0 && step <= 8
                && (step & 1) == 0 && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !writtenChoice.ambiguous() && !page.accidentalGraces.contains(head)) {
            var natural = NaturalSignEvidence.longNaturalOwner(page.gray, page.annotationGray, page.width, page.height, head, page.heads,
                    page.clefOrKeyComponents, accidentalGap, true);
            if (natural != null) {
                page.sourceProvedNaturals.put(head, natural);
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        natural, head, 1, 1, false);
            }
        }
        if (beamCount == 1 && !writtenChoice.ambiguous()
                && (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT)) {
            var sign = DoubleSharpEvidence.pairedPrintedDoubleFlat(page.gray, page.annotationGray, page.width, page.height, page.rawClefGlyphs,
                    head, page.heads, accidentalGap, writtenChoice.glyph());
            if (sign != null) writtenChoice = new WrittenAccidentalChoice(
                    ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT, sign, head, 1, 1, false);
        }
        if (staff.count == 2 && staff.index == 0 && beamCount == 2 && step >= 1 && step <= 7
                && (step & 1) != 0 && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && writtenChoice.ambiguous() && !writtenChoice.naturalPrefix() && !writtenChoice.provedSharp()
                && writtenChoice.glyph() instanceof Component sign
                && BeamOccludedNatural.fadedNatural(page.gray, page.annotationGray, page.width, page.height,
                        sign.minX(), sign.maxX(), sign.minY(), sign.maxY(), head.minX(), head.centerY(), accidentalGap, false)) {
            page.sourceProvedNaturals.put(head, sign);
            writtenChoice = writtenChoice.withAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        }
        if (writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && page.separated.get(head) != null)
            writtenChoice = page.separated.get(head);
    }

    private void resolveChordSigns() {
        page.writtenAccidentalChoices.put(head, writtenChoice);
        writtenAccidental = writtenChoice.accidental();
        boolean clippedLowerSharp = beamCount == 2 && step == -3;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !writtenChoice.ambiguous()
                && staff.count == 2 && staff.index == 0 && (step >= 0 && step <= 16 || clippedLowerSharp)
                && !page.accidentalGraces.contains(head)) {
            Component sharp = null;
            if (clippedLowerSharp) {
                sharp = DoubleSharpEvidence.sharpClippedByPrecedingLedger(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, page.heads, page.clefOrKeyComponents, accidentalGap);
            } else if (step <= 8 && (step & 1) == 0) {
                sharp = DoubleSharpEvidence.compactSharpThroughStaffRule(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, page.heads, page.clefOrKeyComponents, staff.pitchGap);
                if (sharp == null)
                    sharp = DoubleSharpEvidence.shortSlantedSharpOnRule(page.labels, page.gray, page.annotationGray, page.width, page.height,
                            head, page.heads, page.clefOrKeyComponents, staff.pitchGap);
            } else if (step >= 9)
                sharp = DoubleSharpEvidence.tallNarrowSharpBefore(page.gray, page.annotationGray, page.width, page.height,
                        head, page.heads, page.clefOrKeyComponents, staff.pitchGap);
            if (sharp != null) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                writtenChoice = new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_SHARP,
                        sharp, head, 1, 1, false, true);
                page.writtenAccidentalChoices.put(head, writtenChoice);
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && !writtenChoice.ambiguous()
                && writtenChoice.glyph() instanceof Component glyph
                && page.accidentalFragments.containsKey(glyph)
                && glyph.maxX() <= head.minX()
                && head.minX() - glyph.maxX() <= accidentalGap * .65f
                && Math.abs(glyph.centerY() - head.centerY()) <= accidentalGap * .35f) {
            page.rawNaturalGaps.put(head, accidentalGap);
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && (ChordAccidentalEvidence.rawWideDoubleSharp(
                                page.gray, page.width, page.height, crossCandidates, head, accidentalGap)
                        || ChordAccidentalEvidence.rawCompactDoubleSharp(
                                page.labels,
                                page.gray,
                                page.annotationGray,
                                page.width,
                                page.height,
                                crossCandidates,
                                head,
                                accidentalGap,
                                page.heads)))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && DoubleSharpEvidence.rawSharpFromSeed(
                                page.gray, page.width, page.height, page.localAccidentals, head, accidentalGap)
                || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && !DoubleSharpEvidence.hasSingleUpperFlatSpine(
                                page.gray, page.width, (Component) writtenChoice.glyph(), accidentalGap)
                        && completeRawSharpFromSeed(
                                page.gray, page.width, page.height, page.localAccidentals, head, accidentalGap)
                        && !AccidentalOwnership.pairedFlatBeforeSharp(page.gray, page.annotationGray, page.width, page.height,
                                (Component) writtenChoice.glyph(), head, accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && NaturalSignEvidence.pairedCompactChordSharps(
                        page.gray, page.width, page.height, page.localAccidentals, head, page.heads, accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
        if (staff.count == 2 && beamCount == 0 && !page.accidentalGraces.contains(head)
                && (unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                    || unbeamedDuration == ScoreNoteEvent.DURATION_HALF)
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                    || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT)
                && !writtenChoice.ambiguous()) {
            var glyph = NaturalSignEvidence.longNaturalOwner(page.gray, page.annotationGray, page.width, page.height, head, page.heads,
                    writtenChoice.glyph() instanceof Component chosen ? List.of(chosen) : page.clefOrKeyComponents,
                    accidentalGap);
            if (glyph != null) {
                page.sourceProvedNaturals.put(head, glyph);
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                writtenChoice = new WrittenAccidentalChoice(writtenAccidental, glyph, head, 1, 1, false);
                page.writtenAccidentalChoices.put(head, writtenChoice);
            }
        }
        typedStackedAccidental = false;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            int stacked =
                    StackedAccidentalEvidence.stackedAccidentalForWideDyad(
                            page.gray,
                            page.annotationGray,
                            page.width,
                            page.height,
                            page.clefOrKeyComponents,
                            head,
                            page.heads,
                            accidentalGap,
                            staff.top,
                            false,
                            page.splitAccidentalProofs);
            if (stacked != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                writtenAccidental = stacked;
                typedStackedAccidental = true;
            }
        }
        // An earlier detector can already have selected the right pitch.
        // Confirm the separate printed signs without changing that selection.
        if (!typedStackedAccidental
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL))
            StackedAccidentalEvidence.stackedAccidentalForWideDyad(
                    page.gray,
                    page.annotationGray,
                    page.width,
                    page.height,
                    page.clefOrKeyComponents,
                    head,
                    page.heads,
                    accidentalGap,
                    staff.top,
                    false,
                    page.splitAccidentalProofs);
        if (!typedStackedAccidental
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                && StackedAccidentalEvidence.stackedAccidentalForWideDyad(
                                page.gray,
                                page.annotationGray,
                                page.width,
                                page.height,
                                page.clefOrKeyComponents,
                                head,
                                page.heads,
                                accidentalGap,
                                staff.top,
                                true,
                                page.splitAccidentalProofs)
                        == ScoreNoteEvent.ACCIDENTAL_SHARP) {
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            typedStackedAccidental = true;
        }
        if (!typedStackedAccidental && staff.count == 1 && beamCount >= 2
                && writtenAccidental != ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP) {
            int stacked = StackedAccidentalEvidence.ownedStackedAccidentalsOnBeamedSixth(
                    page.gray, page.annotationGray, page.width, page.height, page.clefOrKeyComponents, head, page.heads,
                    accidentalGap, page.clefKeyMembers, page.splitAccidentalProofs);
            if (stacked == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                stacked = StackedAccidentalEvidence.wideJoinedSharpPair(page.gray, page.annotationGray, page.width, page.height,
                        page.clefOrKeyComponents, head, page.heads, accidentalGap, page.clefKeyMembers,
                        page.splitAccidentalProofs);
            if (stacked != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                writtenAccidental = stacked;
                typedStackedAccidental = true;
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            int split = WrittenAccidentalSelection.splitFlatSharpAtDisplacedChord(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, page.localAccidentals, page.heads, head, accidentalGap);
            if (split != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                writtenAccidental = split;
                typedStackedAccidental = true;
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && ChordAccidentalEvidence.rawFlatFromBowl(
                        page.gray,
                        page.width,
                        page.height,
                        ChordAccidentalEvidence.rawFlatCandidates(
                                page.labels, page.gray, page.annotationGray, page.width, page.height,
                                page.localAccidentals, head, page.heads, accidentalGap),
                        head,
                        accidentalGap)) writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && ChordAccidentalEvidence.flatBowlWithCrossingInk(
                        page.labels, page.gray, page.annotationGray, page.width, page.height, page.localAccidentals, head, accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
        if (!typedStackedAccidental
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP)
                && (writtenAccidental != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || !WrittenAccidentalSelection.naturalOwnedByDisplacedHead(page.labels, page.annotationGray, page.width, page.height,
                                page.localAccidentals, head, page.heads, accidentalGap))
                && AccidentalRailEvidence.rawNaturalFromCrossbars(
                        page.gray,
                        page.width,
                        page.height,
                        page.localAccidentals,
                        head,
                        accidentalGap,
                        writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                                ? AccidentalRailEvidence.naturalRecoveryEdge(
                                        page.labels, page.gray, page.annotationGray, page.width, page.height,
                                        page.localAccidentals, head, accidentalGap)
                                : -1)
                && !(writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && writtenChoice.glyph() instanceof Component glyph
                        && !AccidentalRailEvidence.rawNaturalAtSeed(
                                page.annotationGray, page.width, page.height, glyph, head, accidentalGap)
                        && completeRawSharpFromSeed(
                                page.gray, page.width, page.height, page.localAccidentals, head, accidentalGap)
                        && completeRawSharpFromSeed(
                                page.annotationGray, page.width, page.height, page.localAccidentals, head, accidentalGap)))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && AccidentalRailEvidence.naturalBesidePriorNote(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        page.localAccidentals, head, page.heads, accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && AccidentalRailEvidence.naturalFromUpperSpine(
                        page.labels, page.gray, page.width, page.height, page.localAccidentals, head, accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
    }

    private void resolveCourtesySigns() {
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && ChordAccidentalEvidence.stackedNaturalsForChord(
                        page.labels,
                        page.width,
                        page.height,
                        page.localAccidentals,
                        head,
                        page.heads,
                        accidentalGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && staff.count == 2 && staff.index == 0 && step == 8 && !writtenChoice.ambiguous()) {
            Component tall = AccidentalPitchCenters.tallOpeningStaffNatural(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    page.localAccidentals, head, page.heads, accidentalGap, measure.left() * page.width);
            if (tall != null) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                        tall, head, 1, 1, false));
                page.sourceProvedNaturals.put(head, tall);
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && staff.count == 2 && staff.index == 0 && step > 0 && step < 8 && beamCount == 1) {
            var lowerNatural = NaturalSignEvidence.tallNaturalForLowerColumnHead(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, page.localAccidentals, accidentalGap, measure.left() * page.width);
            if (lowerNatural != null && (writtenChoice.glyph() == lowerNatural
                    || writtenChoice.glyph() == null && !writtenChoice.ambiguous())) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                        lowerNatural, head, 1, 1, false));
                page.sourceProvedNaturals.put(head, lowerNatural);
            }
        }
        if (staff.count == 2 && staff.index == 1 && step == 8 && beamCount == 1
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) {
            Component natural = NaturalSignEvidence.openingBassRuleNatural(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, page.localAccidentals, accidentalGap, measure.left() * page.width);
            if (natural != null && (writtenChoice.glyph() == natural
                    || writtenChoice.glyph() == null && !writtenChoice.ambiguous())) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                        natural, head, 1, 1, false));
                page.sourceProvedNaturals.put(head, natural);
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && staff.count == 2 && staff.index == 1 && step >= 10 && step <= 16 && beamCount > 0) {
            Component slender = AccidentalPitchCenters.narrowBassLedgerNatural(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, page.localAccidentals, head, page.heads, accidentalGap);
            if (slender != null) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                        slender, head, 1, 1, false));
            }
        }
        var splitOwner = page.splitNaturals.get(head);
        if (splitOwner != null && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            writtenChoice = new WrittenAccidentalChoice(writtenAccidental, splitOwner, head, 1, 1, false);
            page.writtenAccidentalChoices.put(head, writtenChoice);
            page.sourceProvedNaturals.put(head, splitOwner);
        }
        if (!typedStackedAccidental && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && beamCount == 0 && step < 0 && head.minX() - measure.left() * page.width < accidentalGap * 2) {
            for (var candidate : page.localAccidentals) {
                Component sign = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || sign.maxX() >= head.minX() || head.minX() - sign.maxX() > accidentalGap * .75f
                        || sign.maxX() - sign.minX() < accidentalGap * .35f
                        || sign.maxX() - sign.minX() > accidentalGap * .85f
                        || Math.abs(sign.centerY() - head.centerY()) > accidentalGap * .6f) continue;
                float center = (sign.minX() + sign.maxX()) * .5f;
                if (!SoftPrintedGlyph.natural(page.gray, page.width, page.height, center, head.centerY(), accidentalGap)
                        || !SoftPrintedGlyph.natural(page.annotationGray, page.width, page.height, center, head.centerY(),
                                accidentalGap)) continue;
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                writtenChoice = new WrittenAccidentalChoice(writtenAccidental, sign, head, 1, 1, false);
                page.writtenAccidentalChoices.put(head, writtenChoice);
                page.sourceProvedNaturals.put(head, sign);
                break;
            }
        }
        if (!typedStackedAccidental && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && staff.count == 2 && step == 8 && beamCount == 0) {
            for (var candidate : page.localAccidentals) {
                Component sign = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || sign.maxX() >= head.minX() || head.minX() - sign.maxX() > accidentalGap * .55f
                        || sign.maxX() - sign.minX() < accidentalGap * .65f
                        || sign.maxX() - sign.minX() > accidentalGap * 1.25f
                        || sign.maxY() - sign.minY() < accidentalGap * 1.75f
                        || sign.maxY() - sign.minY() > accidentalGap * 3
                        || Math.abs(sign.centerY() - head.centerY()) > accidentalGap * .35f) continue;
                float center = (sign.minX() + sign.maxX()) * .5f;
                if (!SoftPrintedGlyph.sharp(page.gray, page.width, page.height, center, head.centerY(), accidentalGap)
                        || !SoftPrintedGlyph.sharp(page.annotationGray, page.width, page.height, center, head.centerY(),
                                accidentalGap)) continue;
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                writtenChoice = new WrittenAccidentalChoice(writtenAccidental, sign, head, 1, 1, false);
                page.writtenAccidentalChoices.put(head, writtenChoice);
                break;
            }
        }
        if (!typedStackedAccidental && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && writtenChoice.glyph() instanceof Component seed && !writtenChoice.ambiguous()
                && page.gray != page.annotationGray
                && !AccidentalRailEvidence.rawNaturalAtSeed(page.annotationGray, page.width, page.height, seed, head, accidentalGap)
                // Offset stems and an open counter in both images prove a natural
                // even when there is little space before the following head.
                && !(head.minX() > seed.maxX()
                        && Math.abs(seed.centerY() - head.centerY()) < accidentalGap * .22f
                        && StackedNaturalColumn.offsetNatural(page.labels, page.annotationGray, page.gray,
                                page.width, page.height, seed.minX(), seed.maxX(), head.centerY(), accidentalGap))
                && completeRawSharpFromSeed(page.gray, page.width, page.height, page.localAccidentals, head, accidentalGap)
                && completeRawSharpFromSeed(page.annotationGray, page.width, page.height, page.localAccidentals,
                        head, accidentalGap)) {
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            page.writtenAccidentalChoices.put(head, writtenChoice.withProvedSharp());
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP && !typedStackedAccidental
                && writtenChoice.accidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !writtenChoice.ambiguous() && writtenChoice.glyph() == null
                && staff.count == 2 && staff.index == 0 && beamCount > 0 && (step & 1) == 0
                && step >= 0 && step <= 8 && !page.accidentalGraces.contains(head)) {
            for (var seed : page.localAccidentals) {
                var sign = seed.component();
                if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || !BeamOccludedNatural.fadedNatural(page.gray, page.annotationGray, page.width, page.height,
                                sign.minX(), sign.maxX(), sign.minY(), sign.maxY(), head.minX(), head.centerY(),
                                accidentalGap, true)) continue;
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                writtenChoice = new WrittenAccidentalChoice(writtenAccidental, sign, head, 1, 1, false);
                page.writtenAccidentalChoices.put(head, writtenChoice);
                page.sourceProvedNaturals.put(head, sign);
                break;
            }
        }
        if (staff.count == 1 && step >= 12 && beamCount == 1 && !writtenChoice.ambiguous()
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            var sharp = NaturalSignEvidence.tiltedLedgerSharp(page.gray, page.annotationGray, page.width, page.height, page.localAccidentals,
                    page.heads, head, accidentalGap);
            if (sharp != null) {
                writtenChoice = new WrittenAccidentalChoice(
                        ScoreNoteEvent.ACCIDENTAL_SHARP, sharp, head, 1, 1, false);
                page.writtenAccidentalChoices.put(head, writtenChoice);
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            }
        }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !writtenChoice.ambiguous()) {
            var cross = ChordAccidentalEvidence.staffBoundDoubleSharp(
                    page.labels, page.gray, page.annotationGray, page.width, page.height, measure, head, localPitch, page.heads);
            if (cross != null) {
                page.staffBoundCrosses.add(cross);
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP;
            }
        }
        if ((priorFingerOwnsFlat || priorTouchOwnsFlat)
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT)
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        // The expanded sharp window can borrow the note edge. Recheck the original
        // component before using its staggered spines as a natural.
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP && !typedStackedAccidental
                && !writtenChoice.ambiguous() && writtenChoice.glyph() instanceof Component seed
                && seed.maxX() <= head.minX() && head.minX() - seed.maxX() <= accidentalGap * .6f) {
            for (var glyph : page.rawClefGlyphs) {
                if (glyph.minX() != seed.minX() || glyph.minY() != seed.minY() || glyph.maxY() != seed.maxY()
                        || glyph.maxX() > seed.maxX() || seed.maxX() - glyph.maxX() > accidentalGap * .30f
                        || !NaturalSignEvidence.naturalClippedAboveRule(page.gray, page.annotationGray, page.width, page.height,
                                glyph, head, accidentalGap)) continue;
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(
                        writtenAccidental, glyph, head, 1, 1, false));
                break;
            }
        }
        var sign = page.embeddedNaturalOwners.get(head);
        if (AccidentalRailEvidence.naturalOwner(sign, writtenAccidental, writtenChoice, staff)) {
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                    sign, head, 1, 1, false));
            page.sourceProvedNaturals.put(head, sign);
        }
        if (beamCount == 1 && staff.count == 2 && staff.index == 0 && !writtenChoice.ambiguous()
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) {
            var octave = NaturalSignEvidence.mixedAccidentalsOnDownstemOctave(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, page.localAccidentals, accidentalGap, localBottom - 4 * localGap);
            if (octave != null) {
                page.writtenAccidentalChoices.put(head,
                        new WrittenAccidentalChoice(octave.accidental(), octave.glyph(), head, 1, 1, false));
                writtenAccidental = octave.accidental();
                if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                    page.sourceProvedNaturals.put(head, octave.glyph());
            }
        }
    }

    private void resolvePitch() {
        if (staff.count == 1 && beamCount >= 2
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                && PrintedPitchSteps.sharpJoinedUpperLedgerSpace(page.gray, page.annotationGray, page.width, page.height, head,
                        localBottom, localGap, step)) step--;
        if (staff.count == 1 && beamCount > 0
                && PrintedPitchSteps.pairedInnerRulesBelowFilledSpace(page.gray, page.annotationGray, page.width, page.height, head,
                        localBottom, localGap, step)) step--;
        if (!unpitched && staff.count == 1 && beamCount > 0 && beamCount <= 2
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && PrintedPitchSteps.solidDownstemLedgerStepIsOneHigh(page.gray, page.annotationGray, page.width, page.height, head,
                        localBottom, localGap, step)) step--;
        if (!unpitched && staff.count == 1 && beamCount > 0 && step >= 0 && step <= 8)
            step = PrintedPitchSteps.pitchAtClosingStaffRule(page.gray, page.annotationGray, page.width, page.height, head,
                    measure.right() * page.width, localBottom, localGap, step);
        if (!unpitched && staff.count == 1 && beamCount > 0 && step >= 1 && step <= 7 && (step & 1) != 0)
            step = PrintedPitchSteps.pitchOnPrintedStaffLine(page.gray, page.annotationGray, page.width, page.height, head, localBottom, localGap, step);
        if (!unpitched && staff.count == 1 && beamCount == 2 && position >= .74f
                && (step == 0 || step == 2)) {
            float closingX = measure.right() * page.width;
            float[] phase = PrintedPitchSteps.pairedClosingLowerSpacePhase(page.gray, page.annotationGray, page.width, page.height,
                    head, closingX, localGap, step);
            if (phase != null) {
                step++;
                if ((writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        && PrintedPitchSteps.pairedCompleteFlatAtSpace(page.gray, page.annotationGray, page.width, page.height, head, phase[1])) {
                    writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
                    var choice = page.writtenAccidentalChoices.get(head);
                    if (choice != null && choice.glyph() != null)
                        page.writtenAccidentalChoices.put(head, choice.withAccidental(writtenAccidental));
                    page.sourceProvedNaturals.remove(head);
                    page.rawNaturalGaps.remove(head);
                }
            }
        }
        if (!unpitched && staff.count == 2 && step >= 8 && step <= 16
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                    || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT)) {
            var cancellation = NaturalSignEvidence.tallLedgerCancellation(page.gray, page.annotationGray, page.width, page.height,
                    page.rawClefGlyphs, head, accidentalGap);
            if (cancellation != null) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(writtenAccidental,
                        cancellation, head, 1, 1, false));
                page.sourceProvedNaturals.put(head, cancellation);
            }
        }
        if (!unpitched && sharedUpperLedger != null
                && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                && SharedVoiceStems.sharedFlaggedLedgerFlat(page.gray, page.annotationGray, page.width, page.height, head, localGap)) {
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
            var choice = page.writtenAccidentalChoices.get(head);
            if (choice != null && choice.glyph() != null)
                page.writtenAccidentalChoices.put(head, choice.withAccidental(writtenAccidental));
            page.sourceProvedNaturals.remove(head);
            page.rawNaturalGaps.remove(head);
        }
        if (!unpitched && staff.count == 2 && staff.index == 0 && beamCount == 2
                && step >= 11 && step <= 15 && (step & 1) != 0
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
            var candidate = page.writtenAccidentalChoices.get(head);
            if (candidate != null && !candidate.ambiguous() && candidate.glyph() instanceof Component glyph
                    && LedgerShaftOwnership.pairedUpperLedgerFlatAtNatural(
                            page.gray, page.annotationGray, page.width, page.height, glyph, head, accidentalGap)) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
                page.writtenAccidentalChoices.put(head, candidate.withAccidental(writtenAccidental));
                page.sourceProvedNaturals.remove(head);
                page.rawNaturalGaps.remove(head);
            }
        }

        if (upperLedgerSpace && beamCount == 2 && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && LedgerShaftOwnership.pairedLedgerFlat(page.gray, page.annotationGray, page.width, page.height, head, localGap))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
        if (!unpitched && page.dottedHollowChordHeads.containsKey(head)) {
            beamCount = 0;
            augmentationDots = 1;
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            admissions.add("DOTTED_HOLLOW_CHORD");
        }
        if (ledgerQuarter != null) {
            beamCount = 0;
            unbeamedDuration = 1f;
            page.ledgerQuarterTies.put(head, ledgerQuarter.upperSource());
            if (ledgerQuarter.lowerSource() != null)
                page.ledgerQuarterTies.put(ledgerQuarter.lower(), ledgerQuarter.lowerSource());
        }
        fadedLedgerBeam = fadedLowerLedgerStep != 0
                && CrossedChordRecovery.fadedLowerLedgerBeam(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, fadedLowerLedgerStep, physicalStaff, staff, page.staffs, page.heads, measure);
        if (fadedLedgerBeam) {
            beamCount = 2;
            unbeamedDuration = 0;
            admissions.add("FADED_LEDGER_DOUBLE_RAIL");
        }
        if (beamedBassLedgerThird || beamedBassLedgerFifth) {
            beamCount = 1;
            augmentationDots = 0;
            unbeamedDuration = 0;
        }
        if (bassLedgerThird) {
            beamCount = 0;
            augmentationDots = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
        }
        if (bareLowerChordSpaceStep != 0) {
            beamCount = 0;
            augmentationDots = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("PALE_BASS_CHORD_LOWER_LEDGER_QUARTER");
            page.paleBassRoots.add(head);
        }
        if (!unpitched && staff.count == 1 && step >= 11 && step <= 15 && augmentationDots == 0
                && (beamCount == 2 && unbeamedDuration == 0
                        || beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER)
                && OpposedBeamEvidence.pairedInclinedLedgerEighth(page.gray, page.annotationGray, page.width, page.height, head, localGap,
                        measure, page.heads, beamCount == 2)) {
            beamCount = 1;
            unbeamedDuration = 0;
        }
        if (!unpitched && crossedFlaggedStem != 0) {
            beamCount = 1;
            augmentationDots = 0;
            unbeamedDuration = 0;
        }
        if (paleBassFlag) {
            beamCount = 1;
            unbeamedDuration = 0;
        }
        if (interruptedTripleBass) {
            beamCount = 3;
            unbeamedDuration = 0;
        }
        if (RemoteLedgerEvidence.bareBassQuarter(page.labels, page.gray, page.annotationGray, page.width, page.height, head, staff, highBass,
                unpitched, step, beamCount)) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
        }
        if (remoteBassDoubleStep != 0) {
            beamCount = 2;
            unbeamedDuration = 0;
        }
        if (remoteBassStep == -9) {
            beamCount = 1;
            unbeamedDuration = 0;
        }
        if (denseUpperLedgerStep != 0) {
            beamCount = 4;
            unbeamedDuration = 0;
        }
        if (!unpitched && staff.count == 2 && staff.index == 1 && beamCount == 1
                && augmentationDots == 0 && tremolo[0] == 0
                && !page.recoveredSingleBeamHeads.contains(head) && !page.flaggedTremolos.containsKey(head)
                && FilledHeadContours.bareQuarterBesideHalfDyad(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, localGap, page.heads)) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("BARE_QUARTER_BESIDE_HALF_DYAD");
        }
        if (!unpitched && beamCount > 0 && FadedBeamEvidence.lowerRuleCandidate(staff.count, staff.index, step, beamCount,
                        beamCount == 1 && page.recoveredSingleBeamHeads.contains(head))
                && augmentationDots == 0 && tremolo[0] == 0
                && !page.flaggedTremolos.containsKey(head) && !page.detachedTremolos.containsKey(head)
                && FadedBeamEvidence.lowerRuleStem(page.gray, page.annotationGray, page.width, page.height, head, localPitch[0], localGap, step == 5)) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("BARE_LOWER_RULE_STEM");
        }
        shortHighBassQuarter = !unpitched && staff.count == 2 && staff.index == 1
                && step == 11 && beamCount == 2 && augmentationDots == 0
                && !page.recoveredSingleBeamHeads.contains(head)
                && CrossedChordRecovery.shortBareBassLedgerUpstem(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, page.heads, localBottom, localGap);
    }

    private void readAugmentation() {
        if (shortHighBassQuarter) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("SHORT_BARE_BASS_LEDGER_UPSTEM");
        }
        boolean terminalFermataQuarter = !unpitched && staff.count == 2 && staff.index == 1
                && measureIndex == page.measures.size() - 1 && beamCount == 1 && augmentationDots == 0
                && head.centerY() > localBottom + localGap * 1.45f
                && (measure.right() - measure.left()) * page.width <= localGap * 14
                && FadedBeamEvidence.invertedFermataOwnsShaftTip(page.labels, page.gray, page.annotationGray, page.width, page.height, head, localGap);
        if (terminalFermataQuarter) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            admissions.add("INVERTED_FERMATA_CROSSES_BARE_QUARTER_SHAFT");
        }
        var openingFlag = page.openingBassFlagHeads.get(head);
        if (openingFlag != null && !unpitched && staff.count == 2 && staff.index == 1) {
            position = (openingFlag.attackX() / page.width - measure.left()) / (measure.right() - measure.left());
            step = openingFlag.step();
            beamCount = 1;
            unbeamedDuration = 0;
            augmentationDots = 0;
            provedHalfShaft = -1;
            admissions.add("OWNED_OPENING_BASS_FLAG_CHORD");
        }
        var displacedHalf = !unpitched && staff.count == 2 && staff.index == 1 && beamCount == 0
                && augmentationDots == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                ? HollowChordRecovery.displacedLedgerHalf(page.gray, page.annotationGray, page.width, page.height, head, page.heads, localBottom, localGap, step)
                : null;
        if (displacedHalf != null) {
            step = 10;
            normalizedY = displacedHalf.ledger() / page.height;
            provedHalfShaft = -1;
            admissions.add("OWNED_DISPLACED_BASS_HALF_CHORD_STEM");
        }
        if (!unpitched && lowerOpeningQuarter) {
            step = -4;
            beamCount = 0;
            augmentationDots = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
            if (StackedNaturalColumn.naturalBesideCrossedOctave(page.labels, page.annotationGray, page.gray, page.width, page.height,
                    head.centerX(), head.centerY(), staff.pitchGap)) {
                writtenAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                page.openingLowerLedgerNaturals.add(head);
                var choice = page.writtenAccidentalChoices.get(head);
                if (choice != null && choice.glyph() != null)
                    page.writtenAccidentalChoices.put(head, choice.withAccidental(writtenAccidental));
            }
            admissions.add("OWNED_LOWER_LEDGER_OCTAVE_QUARTER");
        }
        if (!unpitched && staff.count == 2 && staff.index == 1 && beamCount == 0
                && augmentationDots == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_HALF
                && writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            var center = HollowChordRecovery.recenterRuledBassHalf(page.gray, page.annotationGray, page.width, page.height,
                    head, page.heads, localBottom, localGap, step);
            if (center != null) {
                step++;
                normalizedY = center[1] / page.height;
            }
        }
        if (!unpitched && beamCount == 0 && augmentationDots == 0 && step >= 10 && (step & 1) == 0
                && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && UpperLedgerEvidence.isolatedDividedHalf(page.gray, page.annotationGray, page.width, page.height, head, page.heads, localGap)) {
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            provedHalfShaft = -1;
            admissions.add("DIVIDED_LEDGER_HALF");
        }
        if (hollowOctave) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
            provedHalfShaft = -1;
        }

        if (!unpitched && staff.count == 1 && (step == 13 || step == 14)
                && (beamCount == 1 || beamCount == 2)
                && RemoteLedgerEvidence.soloLedgerProof(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, physicalStaff, staff, true)) {
            beamCount = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
        }
        if (flaggedThirdLedgerSpace) {
            beamCount = thirdLedgerFlags;
            unbeamedDuration = 0;
        }
        if (!unpitched && staff.count == 2 && (step == 12 || step == 13 || step == 15 && staff.index == 0))
            step = RegionalPitchFrames.pairedLedgerStep(page.labels, page.gray, page.annotationGray, page.width, page.height, Math.round(head.centerX()),
                    Math.round(head.centerY()), localGap, step, staff.index, writtenAccidental);
        if (staff.count == 2 && page.longLedgerSteps.containsKey(head)) { beamCount = 1; unbeamedDuration = 0; }
        if (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !unpitched
                && (page.sharpBars.owns(head, localGap)
                        || SplitBeamRecovery.isolatedRisingSharp(page.heads, head, localGap, page.labels, page.gray, page.annotationGray, page.width, page.height)))
            writtenAccidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
        event =
                new ScoreNoteEvent(
                                measureIndex,
                                clamp(position),
                                Math.max(-32, Math.min(32, step)),
                                staff.index,
                                staff.count,
                                clamp(normalizedY),
                                false,
                                augmentationDots,
                                beamCount,
                                writtenAccidental,
                                unbeamedDuration)
                        .withKind(
                                unpitched
                                        ? ScoreNoteEvent.Kind.UNPITCHED
                                        : ScoreNoteEvent.Kind.PITCHED)
                        .withStemDirection(unpitched ? crossStem[2]
                                : terminalFermataQuarter ? -1
                                : shortHighBassQuarter ? 1
                                : crossedFlaggedStem != 0 ? crossedFlaggedStem
                                : lowerOpeningQuarter ? 1
                                : openingOctavePartner != null ? -1
                                : paleBassFlagStep == -4 ? 1
                                : interruptedTripleBass ? -1
                                : highBass != null && highBass.isolatedQuarter() ? highBass.quarterStemDirection()
                                : remoteBassDoubleStep != 0 ? -1
                                : remoteBassStep != 0 ? 1
                                : denseUpperLedgerStep != 0 ? -1
                                : fadedLedgerBeam || bassLedgerThird || beamedBassLedgerThird || beamedBassLedgerFifth || bareLowerChordSpaceStep != 0 ? -1
                                : harmonicShaft != 0 ? harmonicShaft : provedHalfShaft);
        event = FilledHeadContours.withSharedTailAttack(event, page.sharedTailBeams.get(head), measure, page.width);
        event = LedgerShaftOwnership.resolveOpenLedger(event, physicalStaff, head, page.gray, page.annotationGray, page.width, page.height);
        // A tie reaching a low hollow head can mimic a half-note stem.
        if (event.staffStep() == -5 && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                && event.stemDirection() == 0 && event.augmentationDots() == 0
                && page.gray != page.annotationGray && sameRaster(page.gray, page.annotationGray)
                && WholeHeadPocketEvidence.bassLedgerWhole(
                        event, page.gray, page.width, page.height, head.centerX(), head.centerY(), localGap)
                && WholeHeadPocketEvidence.bassLedgerWhole(
                        event, page.annotationGray, page.width, page.height, head.centerX(), head.centerY(), localGap)
                && attachedRawStem(page.gray, page.width, page.height, head, localGap) == null
                && attachedRawStem(page.annotationGray, page.width, page.height, head, localGap) == null)
            event = event.withBeamAndStem(0, 0, ScoreNoteEvent.DURATION_WHOLE);
        if (flaggedThirdLedgerSpace) event = event.withStemDirection(1);
        if (lowerCrossedDyad != null) event = event.withBeamAndStem(1, -1, 0).withCrossStaffBeam();
        if (dottedFirstLedgerSpace) {
            event = event.withBeamDotsAndStem(1, 1, 1, 0);
            page.closedDottedLedgerHeads.add(head);
        }
        if (page.recoveredSlashedHeads.contains(head)) {
            event = asEngravedGrace(event, 1).withStemDirection(1);
            event = event.withArticulations(event.articulations() | NoteOrnament.GRACE_SLASH);
        }
        if (bassGraceCompanion != null) event = asEngravedGrace(event, 1);
        if (octaveGrace != null) {
            event = asEngravedGrace(event, octaveGrace.flags()).withStemDirection(1)
                    .withVisualSize(ScoreNoteEvent.VisualSize.CUE);
            event = event.withArticulations(event.articulations() | NoteOrnament.GRACE_SLASH);
        }
        if (paleOpeningUpperStep == 12) {
            event = asEngravedGrace(event, 1).withStemDirection(1);
            page.paleOpeningGraceHeads.add(head);
        }
        if (page.accidentalGraces.contains(head))
            event = event.withArticulations(event.articulations() | NoteOrnament.GRACE);
        if (page.recoveredCreaseGraces.containsKey(head))
            event = event.withArticulations(event.articulations() | NoteOrnament.GRACE);
        if (page.splitTripleGraceHeads.contains(head)) {
            int graceDots = augmentationDots;
            if (graceDots > 0 && !LedgerHeadRecovery.splitTripleGraceDot(page.labels, page.gray, page.annotationGray,
                    page.width, page.height, head, staff.gap, page.dotCandidates))
                graceDots = 0;
            event = event.withBeamDotsAndStem(3, graceDots, 1, 0);
        }
        if (page.recoveredBeamCapGraces.contains(head))
            event = event.withArticulations(event.articulations() | NoteOrnament.GRACE);
        event = PrintedTremoloOwnership.applyPrintedTremolo(event, head, tremolo[0], beamCount, page.printedRuleStrokes,
                page.attachedTremolos, page.flaggedTremolos, page.detachedTremolos, page.dyadCuts);
        event =
                event.withArticulations(
                        event.articulations() | page.recoveredArticulations.getOrDefault(head, 0));
        if (displacedHalf != null) {
            page.printedValueAdmissions.put(head, List.copyOf(admissions));
            var lower = displacedHalf.lower();
            var extra = new ScoreNoteEvent(measureIndex, clamp(position), 9, staff.index, staff.count,
                    lower.centerY() / page.height, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    ScoreNoteEvent.DURATION_HALF).withStemDirection(-1);
            page.printedValueAdmissions.put(lower, List.of("OWNED_DISPLACED_BASS_HALF_CHORD_STEM"));
            page.detected.add(new DetectedNote(extra, lower, staff.gap));
        }
        // A shared shaft between the two ovals is not on the combined component's
        // outer edge. Check the separate heads before accepting a whole-note guess.
        cachedLedgerHalf = !unpitched && page.ledgerHalfUnisonCache.containsKey(head);
        unison = unpitched ? List.of()
                : page.ledgerHalfUnisonCache.getOrDefault(head, List.of());
        if (unison.isEmpty() && !unpitched)
            unison = MergedHeadGroups.sideBySideUnison(page.labels, page.gray, page.width, page.height, head, staff.gap);
    }

    private void emitNotes() {
        boolean stemlessWhole = false;
        if (unison.isEmpty() && !unpitched) {
            unison = page.wholeUnisonCache.getOrDefault(head, List.of());
            stemlessWhole = !unison.isEmpty();
        }
        if (!unison.isEmpty()) {
            // Each printed component remains attached to its own DetectedNote below;
            // Clock proofs can use both physical head centres when a bass half chord owns the offset.
            boolean bassHalfChord = !stemlessWhole && staff.count == 2 && staff.index == 1 && step == 8
                    && FilledHeadContours.ownsDisplacedBassHalfChord(page.labels, page.gray, page.annotationGray, page.width, page.height,
                            unison, page.heads, localGap);
            // Existing opposite-shaft unisons retain a half; proved stemless ovals retain a whole.
            for (int partIndex = 0; partIndex < unison.size(); partIndex++) {
                Component part = unison.get(partIndex);

                Component partCross = LedgerSpaceOwnership.unpitchedCrossHead(page.gray, page.width, page.height, part, staff);
                int[] partStem =
                        partCross == null
                                ? null
                                : LedgerSpaceOwnership.unpitchedStem(page.gray, page.width, page.height, partCross, staff.gap);
                if (partCross != null && partStem == null) continue;
                boolean partUnpitched = partCross != null;
                if (partUnpitched) part = partCross;
                int partBeams =
                        partIndex == 0
                                ? BeamCountEvidence.detectBeamCount(page.beamLabels, page.gray, page.width, page.height, part, staff)
                                : 0;
                if (stemlessWhole && partIndex == 0) {
                    int[] movingStem = StemAttachmentEvidence.attachedRawStem(page.gray, page.width, page.height, part, staff.gap,
                            Math.max(1, Math.round(staff.gap * .16f)), 205);
                    partBeams = detectBeamCount(page.beamLabels, page.gray, page.width, page.height, part,
                            staff, false, false, movingStem);
                }
                int[] partTremolo =
                        TremoloStrokeEvidence.tremoloStrokeCounts(page.gray, page.width, page.height, part, staff, page.heads, null,
                                staff.count >= 3 ? page.printedRuleStrokes : null);
                if (partIndex == 0 && partTremolo[0] > 0)
                    partBeams =
                            TremoloStrokeEvidence.reconcileTremoloBeams(page.gray, page.beamLabels, page.width, page.height, part, staff,
                                    Math.max(0, partBeams - partTremolo[1]), partTremolo);
                float partDuration = partIndex == 0 ? (partBeams > 0 ? 0 : 1) : stemlessWhole ? 4 : 2;
                int partDots =
                        partIndex == 0
                                ? 0
                                : AugmentationDotCount.countAugmentationDots(
                                        page.dotCandidates,
                                        part,
                                        staff.gap,
                                        page.gray,
                                        page.width,
                                        page.height,
                                        true);

                if (partUnpitched) {
                    partBeams =
                            detectBeamCount(
                                    page.beamLabels,
                                    page.gray,
                                    page.width,
                                    page.height,
                                    part,
                                    rhythmStaff,
                                    false,
                                    false,
                                    partStem);
                    partDuration = partBeams == 0 ? ScoreNoteEvent.DURATION_QUARTER : 0f;
                }
                float partPosition = bassHalfChord
                        ? (part.centerX() / page.width - measure.left()) / (measure.right() - measure.left())
                        : position;
                int direction = partUnpitched ? partStem[2] : bassHalfChord ? 1 - 2 * partIndex : 0;
                var separate =
                        new ScoreNoteEvent(
                                        measureIndex,
                                        clamp(partPosition),
                                        partUnpitched
                                                ? PrintedPitchSteps.printedPitchStep(
                                                        page.gray,
                                                        page.width,
                                                        page.height,
                                                        part,
                                                        localBottom,
                                                        localGap)
                                                : step,
                                        staff.index,
                                        staff.count,
                                        partUnpitched
                                                ? clamp(part.centerY() / page.height)
                                                : clamp(normalizedY),
                                        false,
                                        partDots,
                                        partBeams,
                                        partUnpitched
                                                ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                                : writtenAccidental,
                                        partDuration)
                                .withKind(
                                        partUnpitched
                                                ? ScoreNoteEvent.Kind.UNPITCHED
                                                : ScoreNoteEvent.Kind.PITCHED)
                                .withStemDirection(direction);
                if (partTremolo[0] > 0 && !page.printedRuleStrokes.contains(part))
                    separate =
                            separate.withArticulations(
                                    NoteOrnament.withTremolo(0, partBeams + partTremolo[0]));
                if (stemlessWhole || cachedLedgerHalf) {
                    var partFacts = List.of(stemlessWhole ? "EXACT_STEMLESS_WHOLE_UNISON_PART"
                                    : "EXACT_LEDGER_HALF_UNISON_PART",
                            "SHARED_LOGICAL_UNISON_ATTACK",
                            partIndex == 0 ? "PRINTED_FILLED_OVAL_OWNED_SHAFT_PROVED"
                                    : stemlessWhole ? "WHOLE_HEAD_POCKET_PROVED_NO_OWN_SHAFT"
                                            : "RAW_HOLLOW_CORE_OPPOSED_OWNED_SHAFT_PROVED");
                    var partValue = PrintedNoteValues.unisonPart(
                            page.labels, page.gray, page.width, page.height,
                            part, partDuration, partBeams, partIndex == 1, stemlessWhole, partFacts);
                    page.printedValueRoutes.put(part,
                            partValue.withCallerState(partDuration, partBeams, partFacts));
                    page.printedValueAdmissions.put(part, partFacts);
                    page.writtenAccidentalChoices.put(part, AccidentalOwnership.chooseWrittenAccidental(page.labels, page.width,
                            page.height, page.localAccidentals, part, accidentalGap, page.heads, page.gray,
                            page.accidentalFragments));
                }
                if (bassHalfChord && partIndex == 1)
                    page.printedValueAdmissions.put(part, List.of("OWNED_DISPLACED_BASS_HALF_CHORD_STEM"));
                page.detected.add(new DetectedNote(separate, part, staff.gap));
            }
            return;
        }
        float splitGap = PrintedPitchSteps.physicalSplitGap(staff, displacedPhase, recoveredHead);
        List<Component> seconds =
                unpitched ? List.of() : CompactLedgerSteps.sideBySideSeconds(page.labels, page.width, head, splitGap);
        int secondStem = 0;
        float chordPosition = position;
        if (seconds.isEmpty() && !unpitched) {
            var pair = CompactLedgerSteps.sourceDisplacedSeconds(page.labels, page.gray, page.annotationGray, page.width, page.height,
                    head, splitGap, localBottom, localGap);
            if (pair == null)
                pair = CompactLedgerSteps.firstLedgerSeconds(page.labels, page.gray, page.annotationGray, page.width, page.height, head, localBottom, localGap);
            if (pair == null && splitGap <= 8 && !page.reservedHeads.contains(head))
                pair = MergedHeadGroups.compactFilledPair(page.labels, page.gray, page.annotationGray, page.width, page.height, head, splitGap);
            if (pair != null) {
                seconds = pair.heads();
                secondStem = pair.stem();
            }
        }
        if (secondStem == 0 && beamCount == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && BassDyadRecovery.sharedHalfShaft(page.labels, page.gray, page.annotationGray, page.width, page.height, seconds, splitGap))
            unbeamedDuration = ScoreNoteEvent.DURATION_HALF;
        if (secondStem != 0) {
            var owner = seconds.get(secondStem > 0 ? 0 : 1);
            var ownMeasure = page.measures.get(measureIndex);
            // A compact reconstruction locates the shaft directly. Use
            // that common axis as the onset, independent of stem direction.
            float onset = splitGap <= 8
                    ? (seconds.get(0).centerX() + seconds.get(1).centerX()) * .5f : owner.centerX();
            chordPosition += (onset - head.centerX()) / page.width / (ownMeasure.right() - ownMeasure.left());
        }
        int secondBeams = beamCount;
        if (secondBeams == 0 && secondStem != 0 && staff.gap <= 8
                && MergedHeadGroups.smallSecondFlag(page.labels, page.gray, page.annotationGray, page.width, page.height, seconds, staff.gap, secondStem)) {
            secondBeams = 1;
            unbeamedDuration = 0;
        }
        if (secondBeams == 0 && secondStem == 0 && !seconds.isEmpty()
                && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER && augmentationDots == 0) {
            secondStem = MergedHeadGroups.sharedSecondFlag(page.labels, page.gray, page.annotationGray, page.width, page.height, head, seconds, staff.gap);
            if (secondStem != 0) {
                secondBeams = 1;
                unbeamedDuration = 0;
            }
        }
        if (secondBeams == 1 && seconds.size() == 2
                && OpposedStemTips.displacedSecondDoubleFlag(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, rhythmStaff)) secondBeams = 2;
        if (displacedLedger != null && seconds.isEmpty()) {
            float delta = (displacedLedger.centerX() - head.centerX()) / page.width / (measure.right() - measure.left());
            event = event.withPositionInMeasure(position + delta).withStemDirection(1);
        }
        var opposed = secondBeams == 0 && augmentationDots == 0
                ? MergedHeadGroups.opposedSecond(page.labels, page.gray, page.annotationGray, page.width, page.height, seconds, staff.gap) : null;
        // Two displaced heads put their shared shaft inside the component.
        // The outside-edge scan may therefore miss both returns, not just one.
        if (opposed == null && secondBeams == 0 && secondStem == 0 && seconds.size() == 2
                && augmentationDots == 0 && unbeamedDuration == ScoreNoteEvent.DURATION_QUARTER
                && seconds.get(0).centerY() > seconds.get(1).centerY()
                && OpposedStemTips.displacedSecondDoubleFlag(page.beamLabels, page.gray, page.annotationGray, page.width, page.height,
                        head, rhythmStaff, true)) {
            secondBeams = 2;
            secondStem = 1;
            unbeamedDuration = 0;
        }
        // A sharp for the next attack can look like two hooks on the
        // common stem. Only release it when both images show a bare shaft.
        if (secondBeams == 2 && seconds.size() == 2 && secondStem >= 0 && !unpitched
                && augmentationDots == 0 && staff.count == 2
                && BeamCountEvidence.detachedFollowingSharp(page.labels, page.gray, page.annotationGray, page.width, page.height,
                        head, rhythmStaff, page.localAccidentals, page.heads)) {
            secondBeams = 0;
            unbeamedDuration = ScoreNoteEvent.DURATION_QUARTER;
        }
        if (seconds.isEmpty()) page.detected.add(new DetectedNote(event, head, staff.gap));
        else
            for (Component part : seconds) {

                Component partCross = LedgerSpaceOwnership.unpitchedCrossHead(page.gray, page.width, page.height, part, staff);
                int[] partStem =
                        partCross == null
                                ? null
                                : LedgerSpaceOwnership.unpitchedStem(page.gray, page.width, page.height, partCross, staff.gap);
                if (partCross != null && partStem == null) continue;
                boolean partUnpitched = partCross != null;
                if (partUnpitched) part = partCross;
                int partStep = NaturalSignEvidence.displacedPitchStep(page.gray, page.width, page.height, part, localBottom, localGap,
                        staff, partUnpitched, seconds);
                int partAccidental =
                        partUnpitched
                                ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                : AccidentalPitchCenters.displacedPairAccidental(
                                        page.labels,
                                        page.gray,
                                        page.width,
                                        page.height,
                                        page.localAccidentals,
                                        head,
                                        part,
                                        seconds,
                                        accidentalGap,
                                        page.heads, page.annotationGray, page.accidentalFragments);
                // Displaced seconds share the stem/attack, despite their two horizontal
                // centres.
                int partBeams =
                        partUnpitched
                                ? detectBeamCount(
                                        page.beamLabels,
                                        page.gray,
                                        page.width,
                                        page.height,
                                        part,
                                        rhythmStaff,
                                        false,
                                        false,
                                        partStem)
                                : secondBeams;
                float partDuration =
                        partUnpitched
                                ? (partBeams == 0 ? ScoreNoteEvent.DURATION_QUARTER : 0f)
                                : unbeamedDuration;
                // Displaced seconds share the stem/attack, despite their two horizontal
                // centres.
                var chord =
                        new ScoreNoteEvent(
                                        measureIndex,
                                        clamp(chordPosition),
                                        partStep,
                                        staff.index,
                                        staff.count,
                                        clamp(part.centerY() / page.height),
                                        false,
                                        augmentationDots,
                                        partBeams,
                                        partAccidental,
                                        partDuration)
                                .withKind(
                                        partUnpitched
                                                ? ScoreNoteEvent.Kind.UNPITCHED
                                                : ScoreNoteEvent.Kind.PITCHED)
                                .withStemDirection(partUnpitched ? partStem[2] : secondStem)
                                .withArticulations(event.articulations());
                if (opposed != null && !partUnpitched) chord = opposed.assign(chord, part);
                page.detected.add(new DetectedNote(chord, part, staff.gap));
            }
    }
}
