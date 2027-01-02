// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.detectBeamCount;
import static io.github.luckolite.interpreter.ComponentExtraction.componentAuthenticationBudget;
import static io.github.luckolite.interpreter.SharedVoiceStems.anotherHeadOwnsVoiceShaft;
import static io.github.luckolite.interpreter.SharedVoiceStems.bareVoiceTip;
import static io.github.luckolite.interpreter.SharedVoiceStems.sharedBeamTouchesHead;
import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.TerminalBeamRecovery.recordBeamRepair;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** One page per instance. Each phase consumes evidence established by the preceding phases. */
final class PageNoteAnalysis {
    static Analysis analyzeDetectedStaffs(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, RawCourtesyBudget rawCourtesy, List<MeasureRegion> rejectedLedgerRows,
            List<Staff> staffs, DecodePreview preview) {
        return analyzeDetectedStaffs(labels, gray, width, height, measures, annotationGray, rawCourtesy,
                rejectedLedgerRows, staffs, preview, List.of());
    }

    static Analysis analyzeDetectedStaffs(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, RawCourtesyBudget rawCourtesy, List<MeasureRegion> rejectedLedgerRows,
            List<Staff> staffs, DecodePreview preview, List<MixedStaffBrace.SystemPair> tieBraces) {
        return new PageNoteAnalysis(labels, gray, width, height, measures, annotationGray, rawCourtesy,
                rejectedLedgerRows, staffs, preview, tieBraces).read();
    }

    // Inputs are shared with each HeadReading for this page only.
    final byte[] labels;
    final byte[] gray;
    final int width;
    final int height;
    final List<MeasureRegion> measures;
    final byte[] annotationGray;
    final RawCourtesyBudget rawCourtesy;
    final List<MeasureRegion> rejectedLedgerRows;
    final List<Staff> staffs;
    private final DecodePreview preview;
    private final List<MixedStaffBrace.SystemPair> tieBraces;

    // Component identity distinguishes separate attacks even when bounds coincide.
    private IdentityHashMap<Component,RestFigureOrigins.HeadOrigin> restHeadOrigins;
    ExactComponentMembers.Collector memberCollector;
    private ExactComponentMembers.CollectorPair members;
    private List<Component> rawHeadComponents;
    private boolean packedSteps;
    private IdentityHashMap<Component,Component> separateAttacks;
    private IdentityHashMap<Component,List<Component>> physicalSplitCache;
    java.util.Set<Component> compactBassHalfSeconds;
    IdentityHashMap<Component,Integer> crossedFlaggedHeads;
    java.util.Set<Component> wideLedgerThirdHeads;
    private boolean sharedLedgerStorage;
    private IdentityHashMap<Component,Component> exactStackOwners;
    private IdentityHashMap<Component,Staff> sharedLedgerOwners;
    private List<Component> physicalSourceHeads;
    IdentityHashMap<Component,List<Component>> wholeUnisonCache;
    IdentityHashMap<Component,List<Component>> ledgerHalfUnisonCache;
    private long[] ledgerHalfUnisonWork;
    IdentityHashMap<Component,OpeningBassFlagHead> openingBassFlagHeads;
    private IdentityHashMap<Component,Component> recoveredThirdPartners;
    IdentityHashMap<Component,CompactSecondTriad> compactChords;
    IdentityHashMap<Component,TailChordAttack> sharedTailBeams;
    IdentityHashMap<Component,SplitThirdFrame> curvedThirds;
    IdentityHashMap<Component,List<Component>> compactMiddleBows;
    IdentityHashMap<Component,Integer> unlabelledHalfShafts;
    IdentityHashMap<Component,Boolean> sharedLedgerBodies;
    IdentityHashMap<Component,Boolean> sharedUpperLedgerRails;

    // Symbol masks and recovered candidates used by the later pitch and rhythm passes.
    private ExactComponentMembers.Collector symbolMembers;
    ExactComponentMembers.Collector clefKeyMembers;
    List<Component> symbolComponents;
    List<Component> clefOrKeyComponents;
    List<Component> recoveredFadedHeads;
    List<Component> recoveredFilledFragmentHeads;
    Map<Component,Integer> recoveredCreaseGraces;
    private List<Component> recoveredGraceCaps;
    private ArrayList<Component> recoveredOrphanHeads;
    List<CompactGraceRail> compactGraceRails;
    List<Component> splitTripleGraceHeads;
    List<Component> recoveredPaleChordHeads;
    Map<Component,Component> paleChordRhythmHeads;
    List<Component> recoveredShadedChordHeads;
    private List<Component> shadedChordSemanticEvidence;
    Map<Component,Staff> finiteCapFilledHeads;
    private FiniteHollowShaftCap.Budget finiteHollowCapBudget;
    private Map<Staff,List<SymbolStemHeadRecovery.Head>> sparseHeadsByStaff;
    Map<Component,Integer> hollowLedgerThirds;
    IdentityHashMap<Component,Float> ruledHalfChordColumns;
    IdentityHashMap<Component,HollowChordBody> dottedHollowChordHeads;
    ArrayList<SourceLocalAccidental.SplitAccidental> splitAccidentalProofs;
    ArrayList<Object> originalAccidentalGlyphs;
    java.util.HashSet<Component> printedPortatoOwners;
    java.util.HashSet<Component> paleBassRoots;
    java.util.HashSet<Component> paleOpeningGraceHeads;
    IdentityHashMap<Object,WrittenAccidentalChoice> writtenAccidentalChoices;
    List<Component> rawClefGlyphs;
    SharpBars sharpBars;
    private List<Component> notationHeads;
    List<Component> headerGlyphs;
    private java.util.HashMap<Component,Component> crossingMeterHeads;
    private SplitHeader splitHeader;
    private List<Component> headerAccidentals;
    Map<Component,Integer> dyadCuts;
    List<Component> headComponents;
    private IdentityHashMap<Component,Component> slashParents;
    private java.util.HashSet<Component> displacedStackHeads;
    List<Component> heads;
    java.util.HashSet<Component> recoveredSlashedHeads;
    java.util.HashSet<Component> closedDottedLedgerHeads;
    private List<Component> rejectedSlurHeads;
    List<Component> recoveredSingleBeamHeads;
    private List<Component> rejectedBeamHeads;
    Map<Component,Component> splitNaturals;
    private List<SixteenthBeamRailAlias.Tip> diagonalTips;
    java.util.HashSet<Component> wideMergedRailOwners;
    List<Component> recoveredBeamCapGraces;
    java.util.HashSet<Component> clippedSingleRailStarts;
    java.util.HashSet<Component> backwardHookOwners;
    ArrayList<Component> closedBeamEndOwners;
    IdentityHashMap<Component,Boolean> shortDyadEndOwners;
    java.util.Set<Component> risingCapOwners;
    java.util.Set<Component> closedEighthOwners;
    private java.util.Set<Component> knownDownstems;
    java.util.Set<Component> closedQuartetOwners;
    byte[] beamLabels;
    private java.util.HashSet<Component> curvedEntranceOwners;
    private CurvedExitHeads curvedExits;
    List<AccidentalCandidate> accidentalCandidates;
    IdentityHashMap<Component,Component> embeddedNaturalOwners;
    private List<Component> dotEvidenceHeads;
    private List<Component> demotedDotHeads;
    List<Component> accidentalGraces;
    private java.util.HashSet<Component> shaftEndStaccatoOwners;
    List<Component> pairedRoster;
    private List<PairedTremoloInk.Head> pairedProbeHeads;
    Map<Integer,Component> pairedComponents;
    List<PairedTremoloInk.Pair> pairedProbe;
    java.util.Set<Component> continuedBeamHeads;
    IdentityHashMap<Object,PrintedTremoloEndpointValue.Premise> printedEndpointPremises;
    java.util.Set<Component> pairedRailHeads;
    Map<Component,AttachedTremoloInk.Mark> attachedTremolos;
    Map<Component,AttachedTremoloInk.Mark> flaggedTremolos;
    Map<Component,int[]> detachedTremolos;
    List<Component> dotCandidates;
    IdentityHashMap<Component,Component> openingChordFlats;
    List<ScoreKeyChange> initialKeys;
    IdentityHashMap<Object,List<Object>> accidentalFragments;
    IdentityHashMap<Object,Float> rawNaturalGaps;
    IdentityHashMap<Component,Component> sourceProvedNaturals;
    ArrayList<AccidentalCandidate> staffBoundCrosses;
    List<AccidentalCandidate> localAccidentals;
    private List<ScoreRestEvent> splitQuarters;
    IdentityHashMap<Component,WrittenAccidentalChoice> separated;
    List<Component> accidentalInk;
    DotAccidentalSource dotAccidentalSource;
    List<Component> roundedLedgerGraces;
    Map<Component,Integer> recoveredArticulations;
    java.util.Set<Component> reservedHeads;
    private java.util.Set<Component> closedTrebleDyads;
    IdentityHashMap<Component,PrintedValueDecision> printedValueRoutes;
    IdentityHashMap<Component,List<String>> printedValueAdmissions;
    IdentityHashMap<Component,Component> openingLedgerOctave;
    java.util.Set<Component> openingLowerLedgerNaturals;
    List<DetectedNote> detected;
    IdentityHashMap<Component,NoteArticulationDetector.LedgerRows> bassLedgerRows;
    IdentityHashMap<Component,Staff> paleBassOwners;
    IdentityHashMap<Component,int[]> symbolCrosses;
    java.util.Set<CrossHeadIdentity> retainedCrossHeads;
    java.util.Set<Component> closingLedgerSixths;
    IdentityHashMap<Component,Component> ledgerQuarterTies;
    ArrayList<CrossedLedgerDyads> printedCrossedDyads;
    IdentityHashMap<Component,Component> upperLedgerTies;
    java.util.Set<Component> ownedDoubleBeamEnds;
    java.util.Set<Component> sharedFlaggedLedgers;
    byte[] originalInk;
    boolean illustrated;
    java.util.HashSet<Component> printedRuleStrokes;
    LedgerHeads narrowSteps;
    java.util.HashMap<Component,Float> hookedHeads;
    Map<Component,Integer> longLedgerSteps;
    List<Staff> locallyResolved;
    List<Staff> recoveredFrames;
    private List<PrintedRelease> releases;
    private int historicFifths;
    private Map<Component,Component> sharpFragments;
    private IdentityHashMap<Component,Component> cancelledSharps;
    private Map<Component,Component> beamedThirdNaturals;
    private Map<Component,Component> flatBowls;
    private IdentityHashMap<Component,Component> ownedDyadAccidentals;
    private Map<Component,Component> recoveredInlineFlats;
    private List<Component> printedAccidentalHeads;
    private byte[] tieLabels;
    private byte[] tieGray;
    private IdentityHashMap<Component,Component> accidentalCarryOwners;
    private IdentityHashMap<Component,Component> tieSources;
    private List<DetectedNote> joined;
    private List<ScoreRestEvent> closingRests;
    private List<ScoreNoteEvent> result;
    private List<SixteenthRestDetector.Staff> restStaffs;
    private List<ScoreRestEvent> rests;
    private CompactRestArbitration restOwnership;
    private List<DetectedNote> compactDots;
    private List<ScoreRestEvent> verifiedBodies;
    private List<DetectedNote> restBodyHeads;
    private List<ScoreKeyChange> keyChanges;
    private List<Component> resolvedHeads;
    private IdentityHashMap<Component,DyadRestPlacement> dyadRestFrames;
    private SixteenthRestDetector.ClosingQuarterPairs closingQuarterPairs;
    private List<SixteenthRestDetector.UpperChordRest> upperChordRests;
    private List<SixteenthRestDetector.RaisedClosingQuarter> raisedClosingQuarters;
    private List<ScoreNoteEvent> withRests;
    private List<CrossStaffBeamDetector.Head> beamHeads;
    private List<ScoreNoteEvent> tiedNotes;
    private List<ScoreNoteEvent> voicedNotes;
    private ArrayList<RecoveredBassTail> recoveredBassTails;
    private ArrayList<Component> clockFinalHeads;
    private byte[] voiceSource;
    private List<ScoreTremoloSource.Pair> retainedPairs;
    private IdentityHashMap<Object,ObservedFiniteRasterRoles.ComponentProof> clockBarRoles;
    private ArrayList<OctaveAccidentalCarry> accidentalCarries;
    private IdentityHashMap<Component,Component> recoveredNaturalGlyphs;

    private PageNoteAnalysis(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, RawCourtesyBudget rawCourtesy, List<MeasureRegion> rejectedLedgerRows,
            List<Staff> staffs, DecodePreview preview, List<MixedStaffBrace.SystemPair> tieBraces) {
        this.labels = labels;
        this.gray = gray;
        this.width = width;
        this.height = height;
        this.measures = measures;
        this.annotationGray = annotationGray;
        this.rawCourtesy = rawCourtesy;
        this.rejectedLedgerRows = rejectedLedgerRows;
        this.staffs = staffs;
        this.preview = preview;
        this.tieBraces = tieBraces;
    }

    private Analysis read() {
        PrintedStaffDiscovery.removeRejectedLedgerStaffs(staffs, rejectedLedgerRows, measures, height);
        for (Staff staff : staffs) OpeningStaffRecovery.lowerPrintedPitchFrame(staff, annotationGray, width, height);
        if (staffs.isEmpty())
            return new Analysis(
                    List.of(),
                    List.of(),
                    List.of(),
                    ScoreTremoloSource.empty(0),
                    ScoreClockProducerSource.unavailable(0),
                    ScoreClockContextSource.unavailable(0, measures.size(), 0));
        StaffHeadAssignment.followCurvedEnsemble(staffs, measures, gray, annotationGray, width, height);
        collectHeadMasks();
        recoverLedgerAndHollowHeads();
        collectSymbols();
        recoverStaffHeads();
        readClefsAndKeys();
        recoverBeamHeads();
        filterBeamAliases();
        collectArticulationEvidence();
        resolveGraceHeads();
        registerStaffAndChordEvidence();
        locateAccidentals();
        resolvePrintedValues();
        readHeads();
        reconcileAccidentals();
        assignChordSigns();
        joinTiesAndDots();
        resolveCompactDots();
        assembleRestEvidence();
        recoverMissingRests();
        resolveNoteVoices();
        applyVoiceCorrections();
        recoverBassVoices();
        resolveTiedVoices();
        finishRestsAndVoices();
        return captureAnalysis();
    }

    private void collectHeadMasks() {
        restHeadOrigins =
                new java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin>();
        memberCollector = RestTailOwnership.tremoloMemberCollector(gray, labels, width, height);
        members =
                new ExactComponentMembers.CollectorPair(
                        memberCollector,
                        componentAuthenticationBudget(labels.length),
                        componentAuthenticationBudget(labels.length),
                        ComponentExtraction.componentMembershipBudget(),
                        ComponentExtraction.componentMembershipBudget());
        rawHeadComponents =
                ComponentExtraction.findComponents(
                        labels,
                        width,
                        height,
                        OmrMeasurePostProcessor.NOTEHEAD,
                        gray,
                        restHeadOrigins,
                        memberCollector,
                        preview);
        for (var staff : staffs) {
            var repeat = staff.openingRepeat;
            if (repeat == null || staff.index != 0 || staff.count != 2) continue;
            float gap = staff.gap;
            rawHeadComponents.removeIf(q -> q.minX() >= repeat.left() - gap * .25f
                    && q.maxX() <= repeat.right() + gap * .25f && q.centerY() > repeat.top() - 2 * gap
                    && q.centerY() < repeat.bottom() + 2 * gap);
        }
        StaffHeadAssignment.removeRestHeadAliases(rawHeadComponents, staffs, gray, annotationGray, width, height, labels);
        PhysicalStaffOwnership.removeRepeatRuleFragments(rawHeadComponents, measures, staffs, gray, annotationGray, width, height);
        if (preview != null) preview.noteheadsScanned();
        List<Component> wholeColumnEnds = new ArrayList<>();
        for (Component seed : rawHeadComponents) {
            Staff owner = nearestHeadStaff(staffs, seed.centerY());
            if (owner == null) continue;
            float gap = owner.pitchGap;
            OpeningStaffRecovery.recoverWholeColumn(seed, owner, gap, rawHeadComponents, wholeColumnEnds,
                    restHeadOrigins, labels, gray, annotationGray, width, height);
        }
        rawHeadComponents.addAll(wholeColumnEnds);
        packedSteps = staffs.size() == 1
                && CompactLedgerSteps.repeatedStepGroups(rawHeadComponents, staffs.get(0), labels, gray, width, height);
        separateAttacks = packedSteps ? new IdentityHashMap<>() : null;
        physicalSplitCache = new java.util.IdentityHashMap<Component, List<Component>>();
        compactBassHalfSeconds = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        crossedFlaggedHeads = new IdentityHashMap<Component, Integer>();
        wideLedgerThirdHeads = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        sharedLedgerStorage = false;
        exactStackOwners = null;
        sharedLedgerOwners = null;
        physicalSourceHeads = new ArrayList<>();
        wholeUnisonCache = new java.util.IdentityHashMap<Component, List<Component>>();
        ledgerHalfUnisonCache = new java.util.IdentityHashMap<Component, List<Component>>();
        ledgerHalfUnisonWork = new long[] {64_000_000L};
        openingBassFlagHeads = new IdentityHashMap<Component, OpeningBassFlagHead>();
        recoveredThirdPartners = new IdentityHashMap<Component, Component>();
        compactChords = new IdentityHashMap<Component, CompactSecondTriad>();
        sharedTailBeams = new IdentityHashMap<Component, TailChordAttack>();
        curvedThirds = new IdentityHashMap<Component, SplitThirdFrame>();
        compactMiddleBows = new IdentityHashMap<Component, List<Component>>();
        unlabelledHalfShafts = new java.util.IdentityHashMap<Component, Integer>(4);
    }

    private void recoverLedgerAndHollowHeads() {
        for (Component original : rawHeadComponents) {
            List<Component> exactSplit = HollowHeadEvidence.initialHeadSplit(labels, gray, annotationGray, width, height,
                    original, staffs, rawHeadComponents, packedSteps, separateAttacks, memberCollector, unlabelledHalfShafts);
            if (!packedSteps && exactSplit.size() >= 3 && exactSplit.get(0).maxX() < exactSplit.get(1).minX()
                    && exactSplit.get(1).maxX() < exactSplit.get(2).minX()) {
                if (separateAttacks == null) separateAttacks = new IdentityHashMap<>();
                for (var part : exactSplit) separateAttacks.put(part, original);
            }
            if (exactSplit.size() == 1 && exactSplit.get(0) == original) {
                var chord = StackedHeadSplitting.splitCompactSecondTriad(labels, gray, width, height, original,
                        nearestHeadStaff(staffs, original.centerY()), memberCollector);
                if (chord != null) {
                    exactSplit = chord.heads();
                    for (var child : exactSplit) compactChords.put(child, chord);
                }
            }
            if (exactSplit.size() == 1 && exactSplit.get(0) == original) {
                var bridged = FilledHeadContours.splitMergedBeamedThird(
                        labels, gray, width, height, original, staffs, rawHeadComponents, memberCollector);
                if (bridged.isEmpty()) bridged = FilledHeadContours.splitLedgerBridgedBeamedThird(
                        labels, gray, annotationGray, width, height, original, staffs,
                        rawHeadComponents, memberCollector);
                if (bridged.isEmpty()) bridged = MergedHeadGroups.splitTerminalHeadGroup(
                        labels, gray, annotationGray, width, height, original, staffs,
                        rawHeadComponents, memberCollector, sharedTailBeams);
                if (bridged.isEmpty()) bridged = MergedHeadGroups.splitOpeningDownThird(
                        labels, gray, annotationGray, width, height, original, staffs,
                        rawHeadComponents, measures, memberCollector);
                if (bridged.isEmpty()) {
                    bridged = FilledHeadContours.splitCompactBassHollowSecond(labels, gray, annotationGray, width, height, original,
                            nearestHeadStaff(staffs, original.centerY()), memberCollector);
                    compactBassHalfSeconds.addAll(bridged);
                }
                if (bridged.isEmpty()) {
                    var chord = HollowChordRecovery.openingBassFlagChord(labels, gray, annotationGray, width, height, original,
                            staffs, rawHeadComponents, measures, memberCollector);
                    if (chord != null) {
                        float x = chord.upper().centerX();
                        openingBassFlagHeads.put(chord.lower(), new OpeningBassFlagHead(x, 9));
                        openingBassFlagHeads.put(chord.middle(), new OpeningBassFlagHead(x, 10));
                        openingBassFlagHeads.put(chord.upper(), new OpeningBassFlagHead(x, 14));
                        bridged = List.of(chord.lower(), chord.middle());
                    }
                }
                if (bridged.isEmpty()) {
                    bridged = MergedHeadGroups.splitRailOwnedThird(labels, gray, annotationGray, width, height,
                            original, staffs, rawHeadComponents, measures, memberCollector, true);
                    if (bridged.size() == 2) recoveredThirdPartners.put(bridged.get(1), bridged.get(0));
                }
                if (bridged.isEmpty()) bridged = StackedHeadSplitting.splitCurvedThird(labels, gray, annotationGray, width,
                        height, original, staffs, memberCollector, curvedThirds, rawHeadComponents);
                if (!bridged.isEmpty()) exactSplit = bridged;
            }
            boolean wideLedgerThird = false;
            if (exactSplit.size() <= 2) {
                var wide = MergedHeadGroups.splitWidelyBeamedLedgerThird(labels, gray, annotationGray, width, height,
                        original, staffs, rawHeadComponents, measures, exactSplit.size() == 1 ? memberCollector : null);
                if (!wide.isEmpty()) {
                    if (exactSplit.size() == 1) exactSplit = wide;
                    wideLedgerThirdHeads.addAll(exactSplit);
                    wideLedgerThird = true;
                }
            }
            if (!wideLedgerThird && original.maxX() - original.minX() >= 20 && original.maxY() - original.minY() >= 13) {
                var owner = nearestHeadStaff(staffs, original.centerY());
                if (owner != null) {
                    var stack = SeededWholeHeadRecovery.displacedStack(
                            annotationGray == null ? gray : annotationGray, width, height, owner.gap,
                            original.minX(), original.minY(), original.maxX(), original.maxY());
                    if (!stack.isEmpty())
                        exactSplit = stack.stream().map(head -> new Component(
                                head.area(), head.left(), head.right(), head.top(), head.bottom(),
                                head.x(), head.y())).toList();
                }
            }
            var crossedPair = StackedHeadSplitting.splitCrossedLeadAndFlag(labels, gray, annotationGray, width, height,
                    original, exactSplit, rawHeadComponents, staffs);
            if (!crossedPair.isEmpty()) {
                exactSplit = crossedPair;
                crossedFlaggedHeads.put(crossedPair.get(0), 1);
                crossedFlaggedHeads.put(crossedPair.get(1), -1);
            }
            physicalSplitCache.put(original, exactSplit);
            boolean exactSplitOwnersCaptured = false;
            for (Component sourceHead : exactSplit) {
                Staff owner = staffForHead(labels, gray, width, height, staffs, sourceHead);
                if (owner != null
                        && sourceHead.centerY() < owner.top - owner.pitchGap * 2.2f
                        && sourceHead.centerY() >= owner.top - owner.pitchGap * 8) {
                    // Allocate this optional ledger-only storage at the existing ownership
                    // lookup, after an eligible remote head is known. Ordinary staves need none.
                    if (!sharedLedgerStorage
                            && !rawCourtesy.exhausted
                            && rawCourtesy.workLimit - rawCourtesy.workUsed >= 64
                            && rawCourtesy.byteLimit - rawCourtesy.bytesUsed >= 4096
                            && rawCourtesy.prepay(64, 4096)) {
                        sharedLedgerStorage = true;
                        exactStackOwners = new java.util.IdentityHashMap<>();
                        sharedLedgerOwners = new java.util.IdentityHashMap<>();
                    }
                    if (sharedLedgerStorage && rawCourtesy.prepay(1, 64))
                        sharedLedgerOwners.put(sourceHead, owner);
                }
                // At first activation retain every sibling in this original exact split;
                // earlier originals cannot contain an eligible remote owner or activation
                // would already have happened. No new ownership scan is required.
                if (sharedLedgerStorage && !exactSplitOwnersCaptured && exactSplit.size() > 1) {
                    for (Component child : exactSplit)
                        if (rawCourtesy.prepay(1, 64)) exactStackOwners.put(child, original);
                    exactSplitOwnersCaptured = true;
                }
                List<Component> unison = owner == null ? List.of()
                        : MergedHeadGroups.captureStemlessWholeUnison(labels, gray, width, height,
                                sourceHead, owner.gap, memberCollector);
                if (!unison.isEmpty()) {
                    wholeUnisonCache.put(sourceHead, unison);
                    physicalSourceHeads.addAll(unison);
                } else {
                    List<Component> halves = owner == null ? List.of()
                            : MergedHeadGroups.captureLedgerHalfUnison(labels, gray, width, height, sourceHead,
                                    owner, staffs, memberCollector, ledgerHalfUnisonWork);
                    if (halves.isEmpty()) physicalSourceHeads.add(sourceHead);
                    else {
                        ledgerHalfUnisonCache.put(sourceHead, halves);
                        physicalSourceHeads.addAll(halves);
                    }
                }
            }
        }
    }

    private void collectSymbols() {
        sharedLedgerBodies =
                sharedLedgerStorage ? new java.util.IdentityHashMap<Component, Boolean>() : null;
        sharedUpperLedgerRails =
                sharedLedgerStorage ? new java.util.IdentityHashMap<Component, Boolean>() : null;
        if (sharedLedgerStorage)
            for (Component c : physicalSourceHeads) {
                if (!rawCourtesy.prepay(1, 0)) break;
                Staff st = sharedLedgerOwners.get(c);
                if (st == null) continue;
                if (UpperLedgerChains.sharedLedgerBody(
                                labels,
                                gray,
                                width,
                                height,
                                c,
                                st,
                                staffs,
                                physicalSourceHeads,
                                exactStackOwners,
                                rawCourtesy)
                        && rawCourtesy.prepay(1, 64)) sharedLedgerBodies.put(c, Boolean.TRUE);
                if (UpperLedgerChains.completeSharedUpperLedgerChain(
                                labels,
                                gray,
                                width,
                                height,
                                c,
                                st,
                                staffs,
                                physicalSourceHeads,
                                sharedLedgerOwners,
                                ledgerHalfUnisonWork)
                        && rawCourtesy.prepay(1, 64)) sharedUpperLedgerRails.put(c, Boolean.TRUE);
            }
        symbolMembers = members.first;
        clefKeyMembers = members.second;
        symbolComponents =
                ComponentExtraction.findComponents(
                        labels,
                        width,
                        height,
                        OmrMeasurePostProcessor.SYMBOL,
                        gray,
                        null,
                        symbolMembers);
        clefOrKeyComponents =
                ComponentExtraction.findComponents(
                        labels,
                        width,
                        height,
                        OmrMeasurePostProcessor.CLEF_OR_KEY,
                        gray,
                        null,
                        clefKeyMembers);
        if (!members.seal(
                componentAuthenticationBudget(labels.length),
                componentAuthenticationBudget(labels.length),
                componentAuthenticationBudget(labels.length)))
            if (sharedLedgerBodies != null) sharedLedgerBodies.clear();
        recoveredFadedHeads = new ArrayList<>();
        recoveredFilledFragmentHeads = new ArrayList<>();
        recoveredCreaseGraces = new HashMap<>();
        recoveredGraceCaps = new ArrayList<>();
        BassVoiceRecovery.recoverRunHeads(rawHeadComponents, symbolComponents, staffs, labels, gray, width, height);
        var recoveredOvals = new ArrayList<>(OrphanStemHeads.find(labels, gray, width, height, staffs));
        for (var head : rawHeadComponents) {
            var owner = nearestHeadStaff(staffs, head.centerY());
            if (owner == null || head.area() < .5f * owner.gap * owner.gap
                    || head.area() > 1.6f * owner.gap * owner.gap) continue;
            OrphanStemHeads.interior(labels, annotationGray != null && annotationGray.length == gray.length
                    ? annotationGray : gray, width, height, Math.round(head.centerX()),
                    Math.round(head.centerY()), owner.gap, recoveredOvals);
        }
        recoveredOrphanHeads = new ArrayList<Component>();
        for (var oval : recoveredOvals) {
            int x = oval.x(), y = oval.y();
            float gap = oval.gap();
            boolean claimed = false;
            for (var head : rawHeadComponents) {
                if (Math.abs(head.centerX() - x) < gap && Math.abs(head.centerY() - y) < gap) {
                    claimed = true;
                    break;
                }
            }
            if (claimed) continue;
            int dx = Math.round(.6f * gap), dy = Math.round(.46f * gap);
            int area = 0;
            for (int row = y - dy; row <= y + dy; row++)
                for (int col = x - dx; col <= x + dx; col++)
                    if ((gray[row * width + col] & 255) < 155) area++;
            var recovered = new Component(area, x - dx, x + dx, y - dy, y + dy, x, y);
            rawHeadComponents.add(recovered);
            recoveredOrphanHeads.add(recovered);
        }
        List<Component> originalHeads = List.copyOf(rawHeadComponents);
        for (Component first : originalHeads) {
            Staff owner = nearestHeadStaff(staffs, first.centerY());
            if (owner == null || gray == null || owner.gap < 8 || recoveredCreaseGraces.containsKey(first)) continue;
            var firstBox = new CreaseGracePairRecovery.Box(
                    first.minX(), first.minY(), first.maxX(), first.maxY(), first.centerX(), first.centerY());
            if (!CreaseGracePairRecovery.firstFits(firstBox, owner.gap, owner.top, owner.bottom)) continue;
            for (Component principal : originalHeads) {
                if (first == principal || !CreaseGracePairRecovery.principalFits(
                        principal.centerX() - first.centerX(), principal.centerY() - first.centerY(),
                        principal.maxX() - principal.minX() + 1, owner.gap)) continue;
                CreaseGracePairRecovery.Pair pair =
                        CreaseGracePairRecovery.find(
                                gray,
                                width,
                                height,
                                owner.gap,
                                owner.top,
                                owner.bottom,
                                firstBox,
                                new CreaseGracePairRecovery.Box(
                                        principal.minX(),
                                        principal.minY(),
                                        principal.maxX(),
                                        principal.maxY(),
                                        principal.centerX(),
                                        principal.centerY()));
                if (pair == null) continue;
                var box = pair.recovered();
                Component second = null;
                for (Component candidate : rawHeadComponents)
                    if (Math.abs(candidate.centerX() - box.x()) < owner.gap * .6f
                            && Math.abs(candidate.centerY() - box.y()) < owner.gap * .45f) {
                        second = candidate;
                        break;
                    }
                if (second == null) {
                    second =
                            new Component(
                                    (box.right() - box.left() + 1) * (box.bottom() - box.top() + 1),
                                    box.left(),
                                    box.right(),
                                    box.top(),
                                    box.bottom(),
                                    box.x(),
                                    box.y());
                    rawHeadComponents.add(second);
                    recoveredFadedHeads.add(second);
                    recoveredFilledFragmentHeads.add(second);
                }
                recoveredCreaseGraces.put(first, pair.beams());
                recoveredCreaseGraces.put(second, pair.beams());
                for (Component cap : originalHeads)
                    if (cap != first
                            && cap != second
                            && cap.maxX() - cap.minX() + 1 <= owner.gap
                            && cap.maxY() - cap.minY() + 1 <= owner.gap * 1.1f
                            && cap.centerX() >= pair.firstStem() - owner.gap * .25f
                            && cap.centerX() <= pair.firstStem() + owner.gap * .7f
                            && cap.centerY() >= pair.firstEnd() - owner.gap * .2f
                            && cap.centerY() <= pair.firstEnd() + owner.gap)
                        recoveredGraceCaps.add(cap);
                break; // The first accepted pair claims this head for the rest of the search.
            }
        }
        compactGraceRails = LedgerHeadRecovery.recoverAttachedGracePairs(gray, annotationGray, width, height, staffs,
                originalHeads, symbolComponents, rawHeadComponents, recoveredCreaseGraces,
                recoveredFadedHeads, recoveredFilledFragmentHeads);
        splitTripleGraceHeads = new ArrayList<>();
        LedgerHeadRecovery.recoverSplitTripleGracePairs(gray, annotationGray, width, height, staffs, originalHeads,
                rawHeadComponents, recoveredCreaseGraces, recoveredFilledFragmentHeads, splitTripleGraceHeads);
        rawHeadComponents.removeAll(recoveredGraceCaps);
        FragmentedHeadRecovery.recoverFragmentedAndFadedHeads(labels, gray, annotationGray, width, height, staffs,
                rawHeadComponents, recoveredFadedHeads, recoveredFilledFragmentHeads);
        recoveredPaleChordHeads = new ArrayList<>();
        paleChordRhythmHeads = new HashMap<>();
        for (Staff staff : staffs)
            for (PaleChordHeadRecovery.Head recovered :
                    PaleChordHeadRecovery.find(
                            labels,
                            gray,
                            width,
                            height,
                            staff.gap,
                            Math.round(staff.top - staff.gap * 2),
                            Math.round(staff.bottom + staff.gap * 2))) {
                Component existing = null;
                for (Component head : rawHeadComponents)
                    if (Math.abs(head.centerX() - recovered.centerX()) < staff.gap * .8f
                            && Math.abs(head.centerY() - recovered.centerY()) < staff.gap * .65f) {
                        existing = head;
                        break;
                    }
                if (existing != null) {
                    rawHeadComponents.remove(existing);
                    recoveredFadedHeads.remove(existing);
                }
                Component head =
                        new Component(
                                (recovered.right() - recovered.left() + 1)
                                        * (recovered.bottom() - recovered.top() + 1),
                                recovered.left(),
                                recovered.right(),
                                recovered.top(),
                                recovered.bottom(),
                                recovered.centerX(),
                                recovered.centerY());
                rawHeadComponents.add(head);
                recoveredFadedHeads.add(head);
                recoveredPaleChordHeads.add(head);
                paleChordRhythmHeads.put(
                        head,
                        new Component(
                                head.area(),
                                head.minX(),
                                head.maxX(),
                                Math.round(recovered.stemHeadY() - staff.gap * .45f),
                                Math.round(recovered.stemHeadY() + staff.gap * .45f),
                                recovered.centerX(),
                                recovered.stemHeadY()));
            }
        recoveredShadedChordHeads = new ArrayList<>();
        shadedChordSemanticEvidence = new ArrayList<>();
        for (Staff staff : staffs)
            for (ShadedChordHeadRecovery.Chord chord :
                    ShadedChordHeadRecovery.find(
                            labels,
                            gray,
                            width,
                            height,
                            staff.gap,
                            Math.round(staff.top - staff.gap * 3),
                            Math.round(staff.bottom + staff.gap * 4))) {
                List<Component> replaced = new ArrayList<>();
                for (Component existing : rawHeadComponents)
                    if (existing.centerX() >= chord.left() - staff.gap * .15f
                            && existing.centerX() <= chord.right() + staff.gap * .15f
                            && existing.centerY() >= chord.top() - staff.gap * .15f
                            && existing.centerY() <= chord.bottom() + staff.gap * .15f)
                        replaced.add(existing);
                for (Component existing : replaced)
                    if (!recoveredFadedHeads.contains(existing))
                        shadedChordSemanticEvidence.add(existing);
                rawHeadComponents.removeAll(replaced);
                recoveredFadedHeads.removeAll(replaced);
                recoveredFilledFragmentHeads.removeAll(replaced);
                recoveredPaleChordHeads.removeAll(replaced);
                for (Component existing : replaced) paleChordRhythmHeads.remove(existing);
                for (var recovered : chord.heads()) {
                    Component head =
                            new Component(
                                    (recovered.right() - recovered.left() + 1)
                                            * (recovered.bottom() - recovered.top() + 1),
                                    recovered.left(),
                                    recovered.right(),
                                    recovered.top(),
                                    recovered.bottom(),
                                    recovered.centerX(),
                                    recovered.centerY());
                    rawHeadComponents.add(head);
                    recoveredFadedHeads.add(head);
                    recoveredFilledFragmentHeads.add(head);
                    recoveredShadedChordHeads.add(head);
                }
            }
        // Sparse raw ovals already prove a complete contrasted rim and an owned
        // labelled shaft. A genuine hollow unflagged head needs no beam partner.
        finiteCapFilledHeads = new java.util.HashMap<>();
        HollowHeadEvidence.recoverHalfHeadFragments(labels, gray, annotationGray, width, height, staffs, measures,
                rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
        HollowHeadEvidence.recoverRuledHalfDyads(labels, gray, annotationGray, width, height, staffs, measures,
                rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
        finiteHollowCapBudget = new FiniteHollowShaftCap.Budget(262144);
        sparseHeadsByStaff =
                new java.util.IdentityHashMap<>();
    }

    private void recoverStaffHeads() {
        for (Staff owner : staffs) {
            var sparse =
                    SymbolStemHeadRecovery.sparseOvals(
                            labels,
                            gray,
                            width,
                            height,
                            owner.gap,
                            Math.round(owner.top - owner.gap * 2.5f),
                            Math.round(owner.bottom + owner.gap * 2.5f));
            sparseHeadsByStaff.put(owner, sparse);
            if (owner.count == 2 && owner.index == 1 && annotationGray != null && annotationGray != gray)
                HollowHeadEvidence.recenterSparseBassHalves(labels, gray, annotationGray, width, height, owner, staffs, measures,
                        sparse, rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
            // Reuse the printed hollow-head reader when the lower member of
            // a proved pair already owns an oval but neighbouring heads lack labels.
            var candidates = sparse;
            if (owner.count == 2 && owner.index == 1 && !sparse.isEmpty()
                    && annotationGray != null && annotationGray != gray
                    && rawHeadComponents.stream().noneMatch(head -> nearestHeadStaff(staffs, head.centerY()) == owner))
                candidates = SymbolStemHeadRecovery.sparseOvals(labels, gray, width, height, owner.gap,
                        Math.round(owner.top - owner.gap * 2.5f),
                        Math.round(owner.bottom + owner.gap * 2.5f), true);
            for (var recovered : candidates) {
                if (nearestHeadStaff(staffs, recovered.y()) != owner) continue;
                Component candidate =
                        new Component(
                                recovered.area(),
                                recovered.left(),
                                recovered.right(),
                                recovered.top(),
                                recovered.bottom(),
                                recovered.x(),
                                recovered.y());
                if (BeamHeadRecovery.borrowedAccidentalRim(labels, width, candidate)) continue;
                var fragments = LedgerSpaceOwnership.sparseOvalFragments(rawHeadComponents, candidate, owner.gap,
                        gray, annotationGray, width, height);
                if (fragments == null || !fragments.isEmpty() && annotationGray == null
                        || !FilledHeadContours.printedOpenOval(labels, gray, width, height, candidate, owner.gap)
                        // A washed filled core or open hook can pass the ordinary brightness
                        // test. New raw admission requires an actually enclosed central pocket.
                        || !HollowChordRecovery.enclosedHollowInk(gray, width, candidate, true)
                        || !HollowChordRecovery.independentHollowContours(gray, width, height, candidate, owner.gap)
                        || HollowChordRecovery.ruleOnlySparsePocket(labels, gray, annotationGray, width, height, candidate, owner.gap))
                    continue;
                int[] own = attachedRawStem(gray, width, height, candidate, owner.gap);
                if (own != null && fragments.isEmpty() && own[1] > candidate.centerY()
                        && rawHeadComponents.stream().anyMatch(head ->
                                Math.abs(head.centerX() - candidate.centerX()) < .25f * owner.gap
                                && candidate.centerY() - head.centerY() >= .45f * owner.gap
                                && candidate.centerY() - head.centerY() <= .9f * owner.gap
                                && FilledHeadContours.printedFilledOval(gray, width, head, owner.gap)
                                && PairedTremoloInk.flagSlot(labels, gray, annotationGray, width, height,
                                        own[0], head.centerY(), owner.gap, -1)
                                // On a second the aligned centre is the shared axis, not the right lobe.
                                || Math.abs(head.centerX() - own[0]) < .2f * owner.gap
                                && candidate.centerY() - head.centerY() >= .7f * owner.gap
                                && candidate.centerY() - head.centerY() <= 1.1f * owner.gap
                                && HollowHeadEvidence.filledSecondCores(labels, gray, width, head, owner.gap)
                                && PairedTremoloInk.flagSlot(labels, gray, annotationGray, width, height,
                                        own[0], head.centerY() + .25f * owner.gap, owner.gap, -1))) continue;
                if (own == null || LedgerSpaceOwnership.recoveredHookPocket(labels, gray, annotationGray, width, height,
                        candidate, rawHeadComponents, owner.gap)
                        || HeaderHeadExclusions.sparseOvalBorrowsDivider(annotationGray, gray, width, height,
                        measures, staffs, owner, candidate, own)
                        || HeaderHeadExclusions.sparseOvalBorrowsExtendedRule(annotationGray, gray, width, height,
                                measures, owner, candidate, own)) continue;
                boolean rawDerived = !fragments.isEmpty() || !sparse.contains(recovered);
                int[] originalShaft = own;
                if (rawDerived) {
                    originalShaft = attachedRawStem(annotationGray, width, height, candidate, owner.gap);
                    if (originalShaft == null || originalShaft[2] != own[2]
                            || Math.abs(originalShaft[0] - own[0]) > owner.gap * .18f
                            || Math.abs(originalShaft[1] - own[1]) > owner.gap * .30f
                            || !HollowChordRecovery.enclosedHollowInk(annotationGray, width, candidate, true)
                            || !HollowChordRecovery.independentHollowContours(annotationGray, width, height, candidate, owner.gap))
                        continue;
                }
                // A projected staff-height shaft can still end in a complete hollow oval.
                // Require observed paper caps and no unexplained continuation; never waive
                // the existing oval, turning-counter or independently labelled-shaft proofs.
                boolean fullStaffAxis = HollowHeadEvidence.hasWholeStaffAxis(gray, width, height, owner, own[0]);
                boolean dualPaperCap = fullStaffAxis && rawDerived
                        && HollowHeadEvidence.paperCapInsideStaff(gray, width, height, owner, own)
                        && HollowHeadEvidence.paperCapInsideStaff(annotationGray, width, height, owner, originalShaft);
                if (fullStaffAxis && !dualPaperCap
                        && !FiniteHollowShaftCap.proves(
                                gray,
                                width,
                                height,
                                candidate.minX(),
                                candidate.minY(),
                                candidate.maxX(),
                                candidate.maxY(),
                                candidate.centerX(),
                                candidate.centerY(),
                                owner.gap,
                                own,
                                owner.top,
                                owner.bottom,
                                finiteHollowCapBudget)) continue;
                boolean finiteCapFilledBody = false;
                if (fullStaffAxis && !dualPaperCap) {
                    finiteCapFilledBody =
                            PaleFilledHeadBody.isFilled(
                                    gray,
                                    width,
                                    height,
                                    candidate.minX(),
                                    candidate.minY(),
                                    candidate.maxX(),
                                    candidate.maxY(),
                                    candidate.centerX(),
                                    candidate.centerY(),
                                    owner.gap,
                                    finiteHollowCapBudget);
                    if (finiteHollowCapBudget.refused()) continue;
                }
                boolean oppositeHead = false;
                for (Component existing : rawHeadComponents) {
                    // A flag pocket at the other end of a real note's shaft is
                    // not a second hollow head. Require the actual same column
                    // and a long overlapping raw shaft, not nearby x values.
                    if (own[0] < existing.minX() - owner.gap * .3f
                            || own[0] > existing.maxX() + owner.gap * .3f
                            || nearestHeadStaff(staffs, existing.centerY()) != owner) continue;
                    int[] other = attachedRawStem(gray, width, height, existing, owner.gap);
                    if (other == null || other[2] == own[2]) continue;
                    if (other[2] < 0 && Math.abs(own[0] - other[0]) <= .2f * owner.gap
                            && SymbolStemHeadRecovery.ownedUpFlag(labels, gray, annotationGray,
                                    width, height, recovered, other[0], other[1],
                                    existing.centerX(), existing.centerY(), owner.gap)) {
                        oppositeHead = true;
                        break;
                    }
                    if (other[0] != own[0]) continue;
                    float overlap =
                            Math.min(
                                            Math.max(candidate.centerY(), own[1]),
                                            Math.max(existing.centerY(), other[1]))
                                    - Math.max(
                                            Math.min(candidate.centerY(), own[1]),
                                            Math.min(existing.centerY(), other[1]));
                    if (overlap >= owner.gap * 2) {
                        oppositeHead = true;
                        break;
                    }
                }
                if (oppositeHead) continue;
                if (!fragments.isEmpty()) {
                    if (finiteCapFilledBody || !java.util.Collections.disjoint(recoveredFadedHeads, fragments))
                        continue;
                    rawHeadComponents.removeAll(fragments);
                }
                rawHeadComponents.add(candidate);
                if (rawDerived && !finiteCapFilledBody) unlabelledHalfShafts.put(candidate, -own[2]);
                if (fullStaffAxis && finiteCapFilledBody)
                    finiteCapFilledHeads.put(candidate, owner);
                recoveredFadedHeads.add(candidate);
            }
        }
    }

    private void readClefsAndKeys() {
        HollowChordRecovery.recoverOpposedBassLedgerHalf(labels, gray, annotationGray, width, height, staffs, measures,
                rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
        HollowChordRecovery.recoverFirstLedgerHalfCompanions(labels, gray, annotationGray, width, height, staffs,
                rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
        hollowLedgerThirds = HollowChordRecovery.recoverHollowLedgerThirds(labels, gray, annotationGray, width,
                height, staffs, rawHeadComponents, recoveredFadedHeads);
        ruledHalfChordColumns = new IdentityHashMap<Component, Float>();
        HollowHeadEvidence.recoverRuledHalfChordInteriors(labels, gray, annotationGray, width, height, staffs,
                measures, rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts, ruledHalfChordColumns);
        dottedHollowChordHeads = new java.util.IdentityHashMap<Component, HollowChordBody>();
        HollowChordRecovery.recoverDottedHollowBassChords(labels, gray, annotationGray, width, height, staffs, measures,
                symbolComponents, rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts, dottedHollowChordHeads);
        HollowChordRecovery.recoverFragmentedHollowPairs(labels, gray, annotationGray, width, height, staffs, symbolComponents,
                rawHeadComponents, recoveredFadedHeads, unlabelledHalfShafts);
        HollowChordRecovery.recoverSmallHollowSeconds(labels, gray, annotationGray, width, height, staffs, rawHeadComponents,
                recoveredFadedHeads, unlabelledHalfShafts);
        splitAccidentalProofs = new ArrayList<SourceLocalAccidental.SplitAccidental>();
        originalAccidentalGlyphs = new ArrayList<Object>();
        originalAccidentalGlyphs.addAll(symbolComponents);
        originalAccidentalGlyphs.addAll(clefOrKeyComponents);
        printedPortatoOwners = new java.util.HashSet<Component>();
        paleBassRoots = new java.util.HashSet<Component>();
        paleOpeningGraceHeads = new java.util.HashSet<Component>();
        writtenAccidentalChoices =
                new java.util.IdentityHashMap<Object, WrittenAccidentalChoice>();
        rawClefGlyphs = clefOrKeyComponents;
        clefOrKeyComponents =
                HeaderMeterInk.splitClefKeyBridges(labels, gray, width, height, clefOrKeyComponents, staffs);
        // Inspect a complete meter digit before chord splitting can turn its
        // two bowls into separate, individually plausible noteheads.
        sharpBars = OpeningSignatureRuns.pairedSharpBars(labels, gray, annotationGray, width, height,
                rawHeadComponents, staffs, measures);
        notationHeads = new ArrayList<>(rawHeadComponents);
        notationHeads.removeAll(sharpBars.fragments());
        if (staffs.size() == 2 && !measures.isEmpty()) {
            var strips = OmrScoreInterpreter.techniqueGeometry(staffs);
            notationHeads.removeIf(head -> StaffGlyphContact.alias(labels, width, height, head.area(),
                    head.centerX(), head.centerY(), measures.get(0), strips));
        } else if (staffs.size() >= 3 && staffs.size() <= 8) {
            var strips = OmrScoreInterpreter.techniqueGeometry(staffs);
            notationHeads.removeIf(head -> RepeatedQuarterRests.embeddedQuarter(labels, gray, width, height,
                    head.area(), head.centerX(), head.centerY(), strips));
        }
        notationHeads.removeIf(head -> StaffHeadAssignment.embeddedRestTurn(head, staffs, labels, gray, annotationGray, width, height));
        BassClefHeaders.removeBassClefDots(notationHeads, staffs, measures, gray, annotationGray, width, height);
        notationHeads.removeIf(head -> LedgerSpaceOwnership.tripleFlagFragment(
                head, rawHeadComponents, staffs, labels, gray, annotationGray, width, height));
        notationHeads.removeIf(head -> BassClefHeaders.bassClefBulbHead(
                labels, gray, annotationGray, width, height, head, staffs, rawClefGlyphs));
        notationHeads.removeIf(
                head ->
                        PrintedNoteContrast.paperTexture(
                                gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY()));
        headerGlyphs = clefOrKeyComponents;
        crossingMeterHeads = new HashMap<Component, Component>();
        HeaderMeterExclusions.removeMeterFragments(notationHeads, staffs, measures, headerGlyphs, crossingMeterHeads, physicalSplitCache,
                labels, gray, annotationGray, width, height);
        splitHeader = FragmentedHeadRecovery.reservePrintedHeaders(notationHeads, rawHeadComponents, headerGlyphs,
                symbolComponents, staffs, measures, labels, gray, annotationGray, width, height);
        headerAccidentals = splitHeader.signs();
        notationHeads.removeIf(
                head -> {
                    Staff owner = nearestHeadStaff(staffs, head.centerY());
                    return owner != null
                            && head.minY() > owner.pitchBottom + owner.pitchGap * .8f
                            && head.centerY() < owner.pitchBottom + owner.pitchGap * 4.5f
                            && attachedRawStem(gray, width, height, head, owner.pitchGap * .65f)
                                    == null
                            && ConnectedItalicDynamic.matches(
                                    gray,
                                    width,
                                    height,
                                    head.minX(),
                                    head.minY(),
                                    head.maxX(),
                                    head.maxY(),
                                    owner.pitchGap);
                });
        notationHeads.removeIf(
                head ->
                        HeaderSymbolCleanup.isZigzagOrnamentHead(
                                labels, gray, width, height, head, staffs, notationHeads));
        notationHeads.removeIf(
                head -> DoubleBarAccidentals.isTrebleTailHead(labels, width, height, head, staffs, headerGlyphs));
        dyadCuts = HeaderMeterInk.crossedDyadStrokes(notationHeads, physicalSplitCache, labels, gray,
                annotationGray, width, height);
    }

    private void recoverBeamHeads() {
        headComponents = new ArrayList<>();
        slashParents = new IdentityHashMap<Component, Component>();
        displacedStackHeads = new java.util.HashSet<Component>();
        AccidentalState.splitNotationHeads(notationHeads, physicalSplitCache, labels, gray, annotationGray, width, height, staffs,
                displacedStackHeads, slashParents, headComponents);
        heads = new ArrayList<>();
        recoveredSlashedHeads = new java.util.HashSet<Component>();
        closedDottedLedgerHeads = new java.util.HashSet<Component>();
        rejectedSlurHeads = new ArrayList<>();
        List<Component> clippedTerminalSeeds = new ArrayList<>();
        for (Component head : headComponents) {
            Staff staff = staffForHead(labels, gray, width, height, staffs, head);
            // A tiny semantic corner is not an oval-sized head. Establish the entire
            // independently printed cross and its shaft before size/dot arbitration.
            if (staff != null
                    && !recoveredShadedChordHeads.contains(head)
                    && !recoveredFadedHeads.contains(head)
                    && !recoveredFilledFragmentHeads.contains(head)
                    && !recoveredPaleChordHeads.contains(head)
                    && !paleChordRhythmHeads.containsKey(head)
                    && !recoveredCreaseGraces.containsKey(head)) {
                Component originalHead = head;
                head = LedgerSpaceOwnership.completeStemmedSeed(labels, gray, annotationGray, width, height, head, staff);
                if (head != originalHead) {
                    var origin = restHeadOrigins.get(originalHead);
                    if (origin != null) restHeadOrigins.put(head, origin);
                }
            }
            if (staff != null && !LedgerSpaceOwnership.plausibleHead(head, staff.gap)) {
                var compact = LedgerSpaceOwnership.completeSmallSlashedHead(gray, annotationGray, width, height,
                        head, staff, headComponents, measures);
                if (compact != null) {
                    head = compact;
                    recoveredSlashedHeads.add(compact);
                }
            }
            if (staff != null && LedgerSpaceOwnership.plausibleHead(head, staff.gap)) {
                if (CurvedStrokeExclusions.ownedByCurvedStroke(gray, annotationGray, width, height, head, staff, headComponents))
                    rejectedSlurHeads.add(head);
                else heads.add(head);
            } else if (staff != null && staff.count == 1 && staff.gap >= 12
                    && head.maxX() - head.minX() + 1 >= staff.gap * .2f
                    && head.maxX() - head.minX() + 1 < staff.gap * .38f
                    && head.maxY() - head.minY() + 1 >= staff.gap * .36f
                    && head.maxY() - head.minY() + 1 <= staff.gap * .62f
                    && head.area() >= staff.gap * staff.gap * .07f
                    && head.area() <= staff.gap * staff.gap * .15f
                    && head.centerX() > measures.get(measures.size() - 1).right() * width - staff.gap * 3
                    && PrintedNoteValues.completeHeadMembers(labels, width, height, head) != null)
                clippedTerminalSeeds.add(head);
        }
        var terminalLower = OpposedBeamEvidence.closedTerminalLowerLobe(
                labels, gray, width, height, measures, staffs, heads, clippedTerminalSeeds);
        if (terminalLower != null) {
            heads.add(terminalLower);
            recoveredFadedHeads.add(terminalLower);
            recoveredFilledFragmentHeads.add(terminalLower);
        }
        recoveredSingleBeamHeads = new ArrayList<>();
        List<CorroboratedFaintBeam.Proof> recoveredFaintBeams = new ArrayList<>();
        BeamHeadRecovery.recoverSingleBeamHeads(labels, gray, width, height, staffs, sparseHeadsByStaff, heads,
                recoveredFadedHeads, recoveredFilledFragmentHeads, recoveredOrphanHeads,
                recoveredSingleBeamHeads, recoveredFaintBeams);
        if (!recoveredFaintBeams.isEmpty()) {
            heads.removeIf(
                    head -> {
                        Staff staff = nearestHeadStaff(staffs, head.centerY());
                        if (staff == null
                                || head.area() > staff.gap * staff.gap * .36f
                                || head.maxX() - head.minX() + 1 > staff.gap * .85f
                                || head.maxY() - head.minY() + 1 > staff.gap * .65f
                                || StemAttachmentEvidence.attachedRawStem(
                                                gray,
                                                width,
                                                height,
                                                head,
                                                staff.gap,
                                                Math.max(1, Math.round(staff.gap * .16f)),
                                                205)
                                        != null
                                || FadedBeamEvidence.paleStemEndpoint(labels, gray, width, height, head, staff)
                                        != null) return false;
                        return recoveredFaintBeams.stream()
                                .anyMatch(
                                        proof ->
                                                CorroboratedFaintBeam.contains(
                                                        proof, gray, width, height, head.minX(),
                                                        head.minY(), head.maxX(), head.maxY()));
                    });
        }
        BeamJunctionOwnership.registerBeamHeads(labels, annotationGray, width, height, heads, staffs);
        rejectedBeamHeads =
                BeamJunctionOwnership.beamJunctionHeads(gray, labels, width, height, heads, staffs);
        splitNaturals = DoubleBarAccidentals.splitNaturalHeads(labels, gray, annotationGray, width, height,
                heads, staffs, rejectedBeamHeads);
        rejectedBeamHeads.addAll(recoveredGraceCaps);
        diagonalTips = AccidentalRailEvidence.rejectBeamMasks(labels, gray, annotationGray, width, height, heads, staffs, rejectedBeamHeads);
        wideMergedRailOwners = new java.util.HashSet<Component>();
        rejectedBeamHeads.addAll(
                ChordBeamSupport.wideMergedBeamShaftHeads(
                        labels, gray, width, height, heads, staffs, wideMergedRailOwners));
        recoveredBeamCapGraces = AccidentalRailEvidence.filterParallelBeams(labels, gray, annotationGray,
                width, height, heads, rawHeadComponents, staffs, measures, rejectedBeamHeads);
        clippedSingleRailStarts = new java.util.HashSet<Component>();
    }

    private void filterBeamAliases() {
        rejectedBeamHeads.addAll(
                BeamMaskEvidence.clippedTripletRailAliases(
                        labels,
                        gray,
                        annotationGray,
                        width,
                        height,
                        heads,
                        staffs,
                        measures,
                        clippedSingleRailStarts));
        rejectedBeamHeads.addAll(
                BeamMaskEvidence.leadingSingleRailCapMasks(
                        labels, gray, annotationGray, width, height, heads, staffs, measures));
        rejectedBeamHeads.addAll(
                BeamMaskEvidence.interiorOpeningRailMasks(
                        labels, gray, annotationGray, width, height, heads, staffs, measures));
        rejectedBeamHeads.addAll(BeamMaskEvidence.trailingSingleRailCapMasks(
                labels, gray, annotationGray, width, height, heads, staffs, measures));
        rejectedBeamHeads.addAll(BeamMaskEvidence.filledBeamBandHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(BeamMaskEvidence.measuredPairedBeamHeadMasks(
                annotationGray == null ? gray : annotationGray, gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(OpposedBeamEvidence.terminalBeamShaftEndHeads(
                labels, gray, annotationGray, width, height, heads, staffs, measures));

        var backwardHookFragments =
                BeamJunctionOwnership.compactBackwardHookFragments(gray, width, height, heads, staffs);
        backwardHookFragments.putAll(BeamJunctionOwnership.highLedgerHookFragments(
                gray, annotationGray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(backwardHookFragments.keySet());
        backwardHookOwners = new java.util.HashSet<>(backwardHookFragments.values());
        closedBeamEndOwners = new ArrayList<Component>();
        rejectedBeamHeads.addAll(OpposedBeamEvidence.innerBeamShaftEndHeads(
                labels, gray, annotationGray, width, height, heads, staffs, closedBeamEndOwners));
        rejectedBeamHeads.addAll(OpposedBeamEvidence.closedPairedBeamCapMasks(
                labels, gray, annotationGray, width, height, heads, staffs, closedBeamEndOwners));
        rejectedBeamHeads.addAll(OpposedBeamEvidence.staffBeamTipMasks(
                labels, gray, annotationGray, width, height, heads, staffs, closedBeamEndOwners));
        shortDyadEndOwners = new java.util.IdentityHashMap<Component, Boolean>();
        rejectedBeamHeads.addAll(OpposedBeamEvidence.shortDyadBeamEndFragments(
                labels, gray, annotationGray, width, height, heads, staffs, shortDyadEndOwners));
        rejectedBeamHeads.addAll(
                OpposedBeamEvidence.singleLedgerBeamEndHeads(
                        labels,
                        gray,
                        annotationGray,
                        width,
                        height,
                        heads,
                        staffs,
                        measures,
                        closedBeamEndOwners));
        rejectedBeamHeads.addAll(
                ChordBeamSupport.fusedSecondaryBeamHeads(
                        labels, gray, annotationGray, width, height, heads, staffs));
        risingCapOwners = java.util.Collections.newSetFromMap(
                new java.util.IdentityHashMap<Component, Boolean>());
        rejectedBeamHeads.addAll(BeamMaskEvidence.risingPairBeamCapMasks(
                labels, gray, annotationGray, width, height, heads, staffs, risingCapOwners));
        var verifiedRails = BeamBandEvidence.rejectBeamBodyMasks(
                labels, gray, annotationGray, width, height, heads, staffs, rejectedBeamHeads);
        closedEighthOwners = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        knownDownstems = ChordBeamSupport.rejectTaperedBeamEnds(
                labels, gray, annotationGray, width, height, heads, staffs, rejectedBeamHeads);
        closedEighthOwners.addAll(knownDownstems);
        closedQuartetOwners = BeamBandEvidence.closedDoubleBeamQuartets(
                labels, gray, annotationGray, width, height, heads, staffs, measures, rejectedBeamHeads,
                closedEighthOwners);
        // A fused pair must not become a note, but clearing its ink can
        // turn a sixteenth into an eighth on the neighbouring stem.
        heads.removeIf(head -> {
            var local = nearestHeadStaff(staffs, head.centerY());
            if (local == null) return false;
            // Rules passing through the displaced second can mimic a pair of beam strips.
            if (displacedStackHeads.contains(head)) return false;
            if (local.count == 1 && head.maxY() - head.minY() + 1 <= .82f * local.gap
                    && head.maxX() - head.minX() + 1 <= 1.28f * local.gap
                    && head.area() <= .75f * local.gap * local.gap
                    && BeamStripEvidence.betweenRails(labels, gray, annotationGray, width, height,
                            head.centerX(), head.centerY(), local.gap)) return true;
            int rails = BeamStripEvidence.rails(gray, annotationGray, width, height,
                    head.centerX(), head.centerY(), local.pitchGap);
            if (rails == 1) rejectedBeamHeads.add(head);
            // Keep structural labels for adjoining stems and secondary beams.
            return rails > 1 || rails == 0 && BeamStripEvidence.structuralOnly(
                    gray, annotationGray, width, height, head.centerX(), head.centerY(), local.pitchGap)
                    && attachedRawStem(gray, width, height, head, local.pitchGap) == null
                    && attachedRawStem(annotationGray, width, height, head, local.pitchGap) == null;
        });
        heads.removeAll(rejectedBeamHeads);
        if (gray != null) {
            var last = measures.get(measures.size() - 1);
            heads.removeIf(head -> BeamMaskEvidence.terminalBarlineHead(gray, width, height, head, last, staffs));
        }
        var finalMeasure = measures.get(measures.size() - 1);
        heads.removeIf(head -> BeamMaskEvidence.outsideClosingRule(
                gray, annotationGray, width, height, head, finalMeasure, staffs));
        heads.removeIf(head -> BeamMaskEvidence.lowerStaffClosingJoint(
                gray, annotationGray, width, height, head, staffs, measures));
        heads.removeAll(BeamJunctionOwnership.outlinedHookHeads(gray, width, height, heads, staffs));
        heads.removeAll(BeamJunctionOwnership.isolatedBeamTipHeads(gray, width, height, heads, staffs));
        heads.removeAll(BeamJunctionOwnership.trailingGraceFlagHeads(heads, staffs));
        heads.removeAll(BeamJunctionOwnership.inclinedFlagTipHeads(gray, width, height, heads, staffs));
        heads.removeAll(BeamJunctionOwnership.returningFlagHeadFragments(gray, annotationGray, width, height, heads, staffs));
        heads.removeAll(BeamJunctionOwnership.detachedFingeringHeads(gray, width, height, heads, staffs));
        heads.removeAll(BeamJunctionOwnership.detachedTallFingeringHeads(
                gray, annotationGray, width, height, heads, staffs));
        if (!verifiedRails.isEmpty()) rejectedBeamHeads.removeAll(verifiedRails);
    }

    private void collectArticulationEvidence() {
        beamLabels = BeamJunctionOwnership.withoutBeamHeadIslands(labels, width, rejectedBeamHeads);
        heads.removeAll(BeamMaskEvidence.ownedDyadRailMasks(gray, width, height, heads, staffs));
        curvedEntranceOwners = new java.util.HashSet<Component>();
        heads.removeAll(CurvedStrokeExclusions.entranceStrokeFragments(gray, width, height, heads, staffs, curvedEntranceOwners));
        curvedExits = CurvedStrokeExclusions.curvedExitHeadFragments(labels, gray, width, height, heads, staffs);
        heads.removeAll(curvedExits.heads());
        List<Component> shortTies = LedgerHeadRecovery.shortTieBowlHeads(labels, gray, width, height, heads, staffs);
        shortTies.addAll(LedgerHeadRecovery.graceSlurHeads(gray, width, height, heads, staffs));
        shortTies.addAll(LedgerHeadRecovery.openingSlurHookHeads(gray, width, height, heads, staffs));
        shortTies.addAll(LedgerHeadRecovery.stemmedSlurHeads(gray, width, height, heads, staffs));
        shortTies.addAll(LedgerHeadRecovery.returningSlurTips(gray, annotationGray, width, height, heads, staffs));
        heads.removeAll(shortTies);
        rejectedSlurHeads.addAll(shortTies);
        // A bright paper halo can enlarge a printed augmentation dot enough for the model to label it
        // as a second plausible notehead. Demote only small, stemless components immediately to
        // the right of a substantially larger head; grace notes retain their attached stem.
        accidentalCandidates = new ArrayList<>();
        for (Component bar : sharpBars.fragments())
            accidentalCandidates.add(
                    new AccidentalCandidate(bar, OmrMeasurePostProcessor.NOTEHEAD));
        for (Component component : clefOrKeyComponents)
            accidentalCandidates.add(
                    new AccidentalCandidate(component, OmrMeasurePostProcessor.CLEF_OR_KEY));
        for (Component component : symbolComponents)
            accidentalCandidates.add(
                    new AccidentalCandidate(component, OmrMeasurePostProcessor.SYMBOL));
        // A cautionary natural can be circled. Its enclosure is neither a flat
        // beside the next chord nor a tiny independent head beneath the natural.
        List<float[]> naturalEnclosures = new ArrayList<>();
        List<AccidentalCandidate> enclosedCenters = new ArrayList<>();
        for (AccidentalCandidate candidate : accidentalCandidates) {
            Staff staff = nearestHeadStaff(staffs, candidate.component().centerY());
            Component c = candidate.component();
            if (staff == null
                    || candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || c.maxX() - c.minX() < staff.gap * .48f
                    || c.maxX() - c.minX() > staff.gap * 1.1f
                    || c.maxY() - c.minY() < staff.gap * 1.6f
                    || c.maxY() - c.minY() > staff.gap * 3.2f
                    || c.area() < staff.gap * staff.gap * .5f) continue;
            float[] ring =
                    AccidentalEnclosure.find(
                            gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), staff.gap);
            if (ring != null) {
                naturalEnclosures.add(ring);
                enclosedCenters.add(candidate);
            }
        }
        heads.removeIf(
                head ->
                        naturalEnclosures.stream()
                                .anyMatch(
                                        ring ->
                                                AccidentalEnclosure.contains(
                                                        ring, head.minX(), head.minY(), head.maxX(),
                                                        head.maxY())));
        accidentalCandidates.removeIf(
                candidate ->
                        naturalEnclosures.stream()
                                .anyMatch(
                                        ring -> {
                                            Component c = candidate.component();
                                            return AccidentalEnclosure.contains(
                                                            ring, c.minX(), c.minY(), c.maxX(), c.maxY())
                                                    && !enclosedCenters.contains(candidate);
                                        }));
        embeddedNaturalOwners = new IdentityHashMap<Component, Component>();
        heads.removeAll(AccidentalRailEvidence.embeddedNaturalCrossbars(gray, annotationGray, width, height, heads,
                staffs, accidentalCandidates, embeddedNaturalOwners));
        heads.removeAll(
                AccidentalRailEvidence.naturalCrossbarHeads(gray, annotationGray, width, height, heads, staffs, accidentalCandidates));
        // Recovered boxes have no semantic area measurement. Comparing their
        // rectangular area with a clipped semantic head can falsely demote that
        // neighboring real note to a dot. Keep the existing semantic evidence
        // for these relative-size decisions; recovered heads have their own stem.
        dotEvidenceHeads = new ArrayList<>(heads);
        dotEvidenceHeads.removeAll(recoveredFadedHeads);
        // Replacing a fused semantic chord must not erase its preexisting dot
        // ownership. Preserve only measured mask parts, never recovered boxes.
        dotEvidenceHeads.addAll(
                StackedHeadSplitting.splitStackedHeads(
                        labels, gray, width, height, shadedChordSemanticEvidence, staffs));
    }

    private void resolveGraceHeads() {
        demotedDotHeads =
                LedgerSpaceOwnership.augmentationDotHeads(labels, gray, width, height, dotEvidenceHeads, staffs);
        demotedDotHeads.addAll(
                PrintedNoteValues.articulationDotHeads(labels, gray, width, height, dotEvidenceHeads, staffs));
        var shaftEndStaccatos = PrintedNoteValues.shaftEndStaccatoHeads(
                labels, gray, annotationGray, width, height, dotEvidenceHeads, staffs, measures);
        demotedDotHeads.addAll(shaftEndStaccatos.keySet());
        accidentalGraces = new ArrayList<>();
        var graceSeeds =
                DoubleSharpEvidence.joinLocalAccidentalFragments(
                        labels, gray, width, height, accidentalCandidates, staffs);
        for (Component head : demotedDotHeads)
            if (LedgerSpaceOwnership.reducedSharpGrace(
                    labels, gray, width, height, head, heads, staffs, measures, graceSeeds))
                accidentalGraces.add(head);
        demotedDotHeads.removeAll(accidentalGraces);
        if (annotationGray != null) {
            for (var dots = demotedDotHeads.listIterator(); dots.hasNext(); ) {
                Component fragment = dots.next();
                int index = heads.indexOf(fragment);
                if (index < 0) continue;
                Component completed = LedgerSpaceOwnership.completeDownstemSecondFragment(
                        labels, gray, annotationGray, width, height, fragment, heads, staffs);
                if (completed == null) continue;
                heads.set(index, completed);
                dots.remove();
                shaftEndStaccatos.keySet().remove(fragment);
            }
        }
        if (!shaftEndStaccatos.isEmpty() && !accidentalGraces.isEmpty())
            shaftEndStaccatos.keySet().removeAll(accidentalGraces);
        shaftEndStaccatoOwners = new java.util.HashSet<>(shaftEndStaccatos.values());
        heads.removeAll(demotedDotHeads);
        List<Component> stemSlashHeads = StemSlashEvidence.stemSlashFragments(gray, annotationGray, width, height,
                heads, staffs, dyadCuts, labels, slashParents);
        heads.removeAll(stemSlashHeads);
        // A returning tie shoulder can share this stem-adjacent shape. Once rejected
        // as a note, its mask must not obscure the two-ended raw tie proof.
        rejectedSlurHeads.addAll(stemSlashHeads);

        List<Component> longSlurFragments = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null
                    || candidate.area() > staff.gap * staff.gap * .65f
                    || attachedRawStem(gray, width, height, candidate, staff.gap) != null) continue;
            boolean owner = false;
            for (Component main : heads)
                if (main != candidate
                        && main.area() >= candidate.area() * 1.5f
                        && Math.abs(main.centerX() - candidate.centerX()) < staff.gap * 1.5f
                        && Math.abs(main.centerY() - candidate.centerY()) > staff.gap * .7f
                        && Math.abs(main.centerY() - candidate.centerY()) < staff.gap * 3
                        && attachedRawStem(gray, width, height, main, staff.gap) != null) {
                    owner = true;
                    break;
                }
            if (owner
                    && LongSlurFragmentInk.matches(
                            gray,
                            width,
                            height,
                            candidate.minX(),
                            candidate.minY(),
                            candidate.maxX(),
                            candidate.maxY(),
                            candidate.area(),
                            staff.gap)) longSlurFragments.add(candidate);
        }
        heads.removeAll(longSlurFragments);
        List<Component> handwrittenTwos = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null
                    || candidate.centerY() > staff.top + staff.gap * .4f
                    || candidate.centerY() < staff.top - staff.gap * 5
                    || candidate.area() > staff.gap * staff.gap * 1.5f) continue;
            boolean owner = false;
            for (Component main : heads)
                if (main != candidate
                        && main.maxX() - main.minX() + 1 > staff.gap * .8f
                        && Math.abs(main.centerX() - candidate.centerX()) < staff.gap * 2
                        && main.centerY() - candidate.centerY() > staff.gap * 1.2f
                        && main.centerY() - candidate.centerY() < staff.gap * 5) {
                    owner = true;
                    break;
                }
            if (owner
                    && HandwrittenTwoHeadInk.matches(
                            gray,
                            width,
                            height,
                            candidate.minX(),
                            candidate.minY(),
                            candidate.maxX(),
                            candidate.maxY(),
                            staff.gap)) handwrittenTwos.add(candidate);
        }
        heads.removeAll(handwrittenTwos);
        var handwrittenThreeHeads = new ArrayList<Component>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null || candidate.centerY() < staff.top + staff.gap * .18f
                    || candidate.centerY() > staff.top + staff.gap * .88f
                    || candidate.maxX() - candidate.minX() + 1 > staff.gap * 1.85f
                    || candidate.maxY() - candidate.minY() + 1 > staff.gap * 1.3f
                    || !HandwrittenThreeHeadInk.matches(
                        gray, width, height, candidate.centerX(), staff.top, staff.gap)) continue;
            for (Component note : heads) {
                float horizontal = note.centerX() - candidate.centerX();
                float vertical = note.centerY() - candidate.centerY();
                if (horizontal >= staff.gap * .95f && horizontal <= staff.gap * 2.65f
                        && vertical >= staff.gap * .85f && vertical <= staff.gap * 2.1f
                        && note.maxX() - note.minX() + 1 >= staff.gap * .8f
                        && nearestHeadStaff(staffs, note.centerY()) == staff
                        && attachedRawStem(gray, width, height, note, staff.gap) != null) {
                    handwrittenThreeHeads.add(candidate);
                    break;
                }
            }
        }
        heads.removeAll(handwrittenThreeHeads);
        List<Component> segnoFragments = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff != null && candidate.area() <= .22f * staff.gap * staff.gap
                    && candidate.maxX() - candidate.minX() + 1 <= .65f * staff.gap
                    && candidate.maxY() - candidate.minY() + 1 <= .65f * staff.gap
                    && NavigationSegnoGlyphs.ownsCloseFragment(gray, annotationGray, width, height,
                            Math.round(candidate.centerX()), Math.round(candidate.centerY()),
                            PrintedStaffDiscovery.staffRuleAt(staff, 0, Math.round(candidate.centerX()), width), staff.gap)) {
                segnoFragments.add(candidate);
                continue;
            }
            if (staff == null
                    || candidate.centerY() > staff.top - staff.gap * 1.5f
                    || candidate.area() > staff.gap * staff.gap * .5f) continue;
            if (SegnoFragmentInk.matches(
                    gray,
                    width,
                    height,
                    candidate.minX(),
                    candidate.minY(),
                    candidate.maxX(),
                    candidate.maxY(),
                    staff.gap)) segnoFragments.add(candidate);
        }
        heads.removeAll(segnoFragments);
        // Physical evidence retains the complete original roster before notation filtering.
        pairedRoster = new ArrayList<>(physicalSourceHeads);
    }

    private void registerStaffAndChordEvidence() {
        var rosterIdentities = new java.util.IdentityHashMap<Component, Boolean>();
        for (Component component : pairedRoster) rosterIdentities.put(component, true);
        for (Component component : heads)
            if (!rosterIdentities.containsKey(component) && !wholeUnisonCache.containsKey(component)
                    && !ledgerHalfUnisonCache.containsKey(component)) {
                pairedRoster.add(component);
                rosterIdentities.put(component, true);
            }
        pairedProbeHeads = new ArrayList<>();
        pairedComponents = new HashMap<>();
        var exactPixelBudget = new ExactComponentMembers.Budget(64_000_000, 128L * 1024 * 1024);
        int missingPhysicalMembers = 0;
        for (Component head : pairedRoster) {
            Staff owner = staffForHead(labels, gray, width, height, staffs, head);
            // Size cannot remove a genuine producer component from ownership obligations.
            if (owner == null) continue;
            int measure =
                    ScoreGeometry.containingMeasureForStaff(
                            measures, head.centerX() / width, head.centerY() / height, owner, height);
            if (measure < 0) continue;
            int id = pairedProbeHeads.size();
            int[] shaft = attachedRawStem(gray, width, height, head, owner.gap);
            int direction = shaft == null ? 0 : -shaft[2];
            var token = memberCollector.acceptedProbeHead(head, measure, owner.index);
            var footprint =
                    RestTailOwnership.tremoloExactFootprint(
                            memberCollector, head, measure, owner.index, exactPixelBudget);
            if (token == null || footprint.isEmpty()) missingPhysicalMembers++;
            pairedProbeHeads.add(
                    new PairedTremoloInk.Head(
                            id,
                            measure,
                            owner.index,
                            head.centerX(),
                            head.centerY(),
                            owner.gap,
                            direction,
                            footprint,
                            token != null && !footprint.isEmpty(),
                            owner.top,
                            token,
                            shaft == null
                                    ? null
                                    : new int[] {shaft[0], Math.round(head.centerY()), shaft[1]}));
            pairedComponents.put(id, head);
        }
        FringeProfileDiagnostics.record(
                "NORMAL_PHYSICAL_ROSTER\theads="
                        + pairedProbeHeads.size()
                        + " missing="
                        + missingPhysicalMembers
                        + " earlyComponents="
                        + physicalSourceHeads.size()
                        + " liveHeads="
                        + heads.size());
        var pairedDiscovery = PairedTremoloInk.discover(gray, width, height, pairedProbeHeads);
        pairedProbe = new ArrayList<>();
        continuedBeamHeads = java.util.Collections.newSetFromMap(
                new java.util.IdentityHashMap<Component, Boolean>());
        for (var pair : pairedDiscovery.pairs())
            if (!BeamHeadRecovery.continuesPrintedBeam(gray, width, pairedProbeHeads, pairedComponents,
                    pair, continuedBeamHeads)
                    && !PairedTremoloInk.explainedByPrint(
                            pair, pairedProbeHeads, gray, annotationGray, labels, width, height))
                pairedProbe.add(pair);
        printedEndpointPremises =
                new java.util.IdentityHashMap<Object, PrintedTremoloEndpointValue.Premise>();
        var ambiguousPrintedEndpointPremises =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<Object, Boolean>());
        var printedEndpointBudget =
                new ExactComponentMembers.Budget(256_000_000, 128L * 1024 * 1024);
        for (var pair : pairedProbe)
            for (var entry :
                    PrintedTremoloEndpointValue.capture(
                                    pairedDiscovery,
                                    pair,
                                    pairedComponents,
                                    memberCollector,
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    printedEndpointBudget)
                            .entrySet())
                if (printedEndpointPremises.putIfAbsent(entry.getKey(), entry.getValue()) != null)
                    ambiguousPrintedEndpointPremises.add(entry.getKey());
        for (var ambiguous : ambiguousPrintedEndpointPremises)
            printedEndpointPremises.remove(ambiguous);
        pairedRailHeads = new java.util.HashSet<>();
        for (var pair : pairedProbe)
            for (int id : pair.railHeadIds()) pairedRailHeads.add(pairedComponents.get(id));
        heads.removeAll(pairedRailHeads);
        heads.removeIf(head -> {
            var owner = nearestHeadStaff(staffs,head.centerY());
            return owner != null && head.maxX()-head.minX()+1 <= owner.gap
                    && head.maxY()-head.minY()+1 <= .72f*owner.gap
                    && PackedHeadRecovery.pairedRailFragment(labels,gray,width,height,Math.round(head.centerX()),
                            Math.round(head.centerY()),owner.gap);
        });
        attachedTremolos = new HashMap<>();
        flaggedTremolos = new HashMap<>();
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null || head.maxX() - head.minX() + 1 < staff.gap) continue;
            boolean open = hasOpenCenter(labels, gray, width, height, head, staff.gap);
            int[] stem = attachedRawStem(gray, width, height, head, staff.gap);
            var mark =
                    stem == null
                            ? null
                            : AttachedTremoloInk.find(
                                    gray,
                                    width,
                                    height,
                                    stem[0],
                                    stem[2] > 0 ? head.maxY() : head.minY(),
                                    stem[1],
                                    stem[2],
                                    staff.gap);
            // Paper normalization can flatten strokes where they cross staff lines.
            // Check the original aligned ink on the same verified stem of a hollow head.
            if (mark == null && open && stem != null && annotationGray != gray)
                mark = AttachedTremoloInk.find(annotationGray, width, height, stem[0],
                        stem[2] > 0 ? head.maxY() : head.minY(), stem[1], stem[2], staff.gap);
            if (mark == null && open)
                mark =
                        AttachedTremoloInk.fadedStem(
                                gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(),
                                staff.gap);
            if (open && mark != null && StaffLocalRules.ruledTriple(gray, annotationGray,
                    width, height, head.centerX(), head.minX(), head.maxX(), staff.gap, stem, mark))
                continue;
            if (mark != null) {
                boolean chord = false;
                for (Component other : heads)
                    if (other != head
                            && other.centerY() >= mark.top()
                            && other.centerY() <= mark.bottom()
                            && Math.abs(other.centerX() - (mark.left() + mark.right()) * .5f)
                                    < staff.gap * 2
                            && hasOpenCenter(labels, gray, width, height, other, staff.gap)) {
                        chord = true;
                        break;
                    }
                if (!chord && open) attachedTremolos.put(head, mark);
                if (!chord && !open && stem != null
                        && (stem[1] - (stem[2] > 0 ? mark.bottom() : mark.top())) * stem[2]
                                >= staff.gap * .8f
                        && CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, staff.gap,
                                stem[0], stem[1], stem[2] < 0)
                        && BassClefHeaders.rawDetachedFlags(gray, labels, width, height, head, staff.gap) <= 1
                        && TremoloStrokeEvidence.beamsBeyondTremolo(gray, labels, width, height, head, staff) == 0)
                    flaggedTremolos.put(head, mark);
            }
        }
        heads.removeIf(
                head ->
                        attachedTremolos.entrySet().stream()
                                .anyMatch(
                                        entry -> {
                                            var mark = entry.getValue();
                                            return head != entry.getKey()
                                                    && head.minX() >= mark.left()
                                                    && head.maxX() <= mark.right()
                                                    && head.minY() >= mark.top()
                                                    && head.maxY() <= mark.bottom();
                                        })
                                || flaggedTremolos.entrySet().stream().anyMatch(entry -> {
                                    var mark = entry.getValue();
                                    if (head == entry.getKey() || head.minX() < mark.left()
                                            || head.maxX() > mark.right() || head.minY() < mark.top()
                                            || head.maxY() > mark.bottom()) return false;
                                    float gap = (mark.right() - mark.left()) * .5f;
                                    float column = (mark.left() + mark.right()) * .5f;
                                    if (Math.abs(head.centerX() - column) > gap * .3f) return false;
                                    int[] stem = attachedRawStem(gray, width, height, head, gap);
                                    return stem == null || Math.abs(stem[0] - column) <= gap * .15f;
                                }));
        detachedTremolos = new HashMap<>();
        for (Component head : heads) {
            if (attachedTremolos.containsKey(head)) continue;
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null
                    || head.maxX() - head.minX() + 1 < staff.gap * 1.4f
                    || !hasOpenCenter(labels, gray, width, height, head, staff.gap)
                    || attachedRawStem(gray, width, height, head, staff.gap) != null) continue;
            int[] mark = DetachedDotEvidence.detachedTremolo(gray, width, height, head, staff.gap);
            if (mark != null) {
                boolean chord = false;
                for (Component other : heads)
                    if (other != head
                            && other.centerX() >= mark[0]
                            && other.centerX() <= mark[1]
                            && other.centerY() >= mark[2]
                            && other.centerY() <= mark[3]
                            && hasOpenCenter(labels, gray, width, height, other, staff.gap)
                            && (HollowChordRecovery.enclosedHollowInk(gray, width, other)
                                    || OpposedStemTips.openStackShaft(labels, gray, width, height, head, other, staff.gap))) {
                        chord = true;
                        break;
                    }
                if (!chord) detachedTremolos.put(head, mark);
            }
        }
        heads.removeIf(
                head ->
                        detachedTremolos.entrySet().stream()
                                .anyMatch(
                                        entry -> {
                                            int[] mark = entry.getValue();
                                            return head != entry.getKey()
                                                    && head.minX() >= mark[0]
                                                    && head.maxX() <= mark[1]
                                                    && head.minY() >= mark[2]
                                                    && head.maxY() <= mark[3];
                                        }));
    }

    private void locateAccidentals() {
        heads.removeIf(head -> HeaderSymbolCleanup.isTrebleCurlFragment(head, staffs, headerGlyphs));
        heads.removeIf(
                head ->
                        HeaderMeterInk.isHeaderMeterDigit(
                                labels, gray, width, height, head, staffs, headerGlyphs)
                                && !HeaderMeterExclusions.flaggedSecond(labels, gray, annotationGray, width, height, head, staffs));
        List<PlayingTechniqueDetector.Staff> directionStaffs = new ArrayList<>();
        for (Staff staff : staffs)
            directionStaffs.add(
                    new PlayingTechniqueDetector.Staff(
                            staff.top, staff.bottom, staff.gap, staff.index, staff.count));
        var printedOctaves = OctaveMarkDetector.printedWords(gray, width, height, directionStaffs);
        heads.removeIf(
                head ->
                        OctaveMarkDetector.containsPrintedMark(
                                printedOctaves, head.centerX(), head.centerY(), width, height));
        dotCandidates = new ArrayList<>(symbolComponents);
        for (Component component : headComponents)
            if (!heads.contains(component)) dotCandidates.add(component);
        // A repeated key signature may sit close enough to the first note to look local.
        // Keep its recognized glyphs out of both semantic and raw accidental recovery.
        List<Component> inlineSharpAliases = new ArrayList<>();
        openingChordFlats = new IdentityHashMap<Component, Component>();
        if (preview != null) preview.readingKeys();
        initialKeys = KeySignatureChanges.detectKeyChangesWithHeaders(
                labels,
                gray,
                annotationGray,
                width,
                height,
                measures,
                staffs,
                accidentalCandidates,
                heads,
                headerAccidentals,
                rawCourtesy,
                annotationGray,
                inlineSharpAliases,
                openingChordFlats, List.of());
        if (!measures.isEmpty())
            ClefFrameEvidence.reservePairedOpeningFlatGlyphs(labels, gray, annotationGray, width, height, measures.get(0),
                    staffs, accidentalCandidates, heads, initialKeys, headerAccidentals);
        heads.removeAll(inlineSharpAliases);
        dotCandidates.removeAll(inlineSharpAliases);
        if (preview != null) preview.keySignatures(List.copyOf(initialKeys));
        accidentalFragments = new java.util.IdentityHashMap<Object, List<Object>>();
        rawNaturalGaps = new java.util.IdentityHashMap<Object, Float>();
        sourceProvedNaturals = new IdentityHashMap<Component, Component>();
        staffBoundCrosses = new ArrayList<AccidentalCandidate>();
        localAccidentals =
                new ArrayList<>(
                        DoubleSharpEvidence.joinLocalAccidentalFragments(
                                labels,
                                gray,
                                width,
                                height,
                                accidentalCandidates,
                                staffs,
                                accidentalFragments));
        ChordAccidentalEvidence.retainFlatSeeds(labels, gray, annotationGray, width, height, accidentalCandidates, localAccidentals, staffs);
        DoubleSharpEvidence.rejectRuleUnions(labels, gray, annotationGray, width, height, localAccidentals, staffs, measures);
        localAccidentals.removeIf(candidate -> headerAccidentals.stream()
                .anyMatch(header -> ClefFrameEvidence.headerContainsAccidental(header, candidate.component())));
        splitQuarters = FadedBeamEvidence.splitQuarterTurns(localAccidentals, heads, staffs, measures,
                labels, gray, annotationGray, width, height);
        localAccidentals.removeIf(
                candidate -> {
                    Component c = candidate.component();
                    Staff owner = nearestHeadStaff(staffs, c.centerY());
                    return candidate.label() == OmrMeasurePostProcessor.SYMBOL
                            && owner != null
                            && RestVerticalWave.crosses(
                                    gray, width, height, c.minX(), c.maxX(), c.minY(), c.maxY(), owner.gap);
                });
        localAccidentals.removeIf(candidate -> LedgerSpaceOwnership.joinedGraceTailAccidental(candidate, heads, staffs));
        localAccidentals.removeIf(
                candidate ->
                        LedgerSpaceOwnership.attachedGraceFlag(labels, gray, width, height, candidate, heads, staffs));
        localAccidentals.removeAll(
                LedgerSpaceOwnership.noteParentheses(gray, width, height, localAccidentals, heads, staffs));
        separated = new IdentityHashMap<Component, WrittenAccidentalChoice>();
        // A connected bar can widen a valid sharp beyond the classifier's input range.
        for (var candidate : localAccidentals) {
            var part = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || part.maxX() - part.minX() < 12) continue;
            var owner = nearestHeadStaff(staffs, part.centerY());
            if (owner == null || owner.count < 2) continue;
            int left = RepeatBarlineNoteAliases.afterRule(labels, gray, annotationGray, width, height,
                    part.minX(), part.maxX(), part.minY(), part.maxY(), owner.top, owner.gap, owner.index, owner.count);
            if (left < 0) continue;
            var body = HeaderMeterInk.clefKeySlice(labels, width, part, left, part.maxX(), null);
            if (body == null) continue;
            var split = new AccidentalCandidate(body, candidate.label());
            float pitch = AccidentalPitchCenters.uprightSharpPitchCenter(labels, width, height, split, owner.gap, null, true);
            if (!Float.isFinite(pitch)) continue;
            Component target = null;
            for (var head : heads) {
                int distance = head.minX() - body.maxX();
                if (distance < 1 || distance > owner.gap * .7f
                        || Math.abs(head.centerY() - pitch) > owner.gap * .35f) continue;
                if (target != null) {
                    target = null;
                    break;
                }
                target = head;
            }
            if (target != null) separated.put(target, separated.containsKey(target) ? null
                    : new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_SHARP,
                            body, target, 1, 1, false, true));
        }
        for (var candidate : localAccidentals) {
            var ownerStaff = nearestHeadStaff(staffs, candidate.component().centerY());
            if (ownerStaff != null) ChordAccidentalEvidence.separateStackedChordSigns(labels, width, height, candidate, heads, staffs,
                    ownerStaff, separated, gray, annotationGray, clefKeyMembers);
        }
        localAccidentals =
                ChordAccidentalEvidence.splitTouchingChordAccidentals(
                        labels, width, height, localAccidentals, heads, staffs);
        heads.removeAll(
                AccidentalRailEvidence.doubleSharpArmHeads(
                        gray, annotationGray, width, height, heads, staffs, localAccidentals));
        // A header key glyph must not act as the local accidental of a grace head.
        List<Component> rejectedAccidentalGraces = new ArrayList<>();
        for (Component head : accidentalGraces)
            if (!LedgerSpaceOwnership.reducedSharpGrace(
                    labels, gray, width, height, head, heads, staffs, measures, localAccidentals))
                rejectedAccidentalGraces.add(head);
        heads.removeAll(rejectedAccidentalGraces);
        dotCandidates.addAll(rejectedAccidentalGraces);
        accidentalGraces.removeAll(rejectedAccidentalGraces);
        accidentalInk = new ArrayList<>();
        for (AccidentalCandidate candidate : localAccidentals) {
            Staff staff = nearestHeadStaff(staffs, candidate.component().centerY());
            if (staff != null
                    && (AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, staff.gap)
                            || AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, staff.gap)
                            || AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, staff.gap)
                            || DoubleSharpGlyph.matches(
                                    labels,
                                    width,
                                    height,
                                    candidate.component().minX(),
                                    candidate.component().minY(),
                                    candidate.component().maxX(),
                                    candidate.component().maxY(),
                                    (byte) 0,
                                    staff.gap)
                            || DoubleSharpGlyph.matchesRaw(
                                    gray,
                                    width,
                                    height,
                                    candidate.component().minX(),
                                    candidate.component().minY(),
                                    candidate.component().maxX(),
                                    candidate.component().maxY(),
                                    staff.gap))) accidentalInk.add(candidate.component());
        }
        dotAccidentalSource = new DotAccidentalSource(labels, annotationGray, localAccidentals);
        roundedLedgerGraces =
                UpperLedgerEvidence.roundedLedgerGraceHeads(labels, gray, width, height, heads, staffs);
        recoveredArticulations =
                OpeningStaffRecovery.recoverDetachedArticulations(gray, width, height, heads, staffs);
        BassDyadRecovery.recoverMixedMaskLowerThirds(labels, gray, annotationGray, width, height, staffs, heads,
                recoveredFilledFragmentHeads);
    }

    private void resolvePrintedValues() {
        RailJunctionHeads.recoverEnsembleInk(staffs, heads, recoveredFilledFragmentHeads, measures, labels, gray, annotationGray, width, height);
        SplitBeamRecovery.recoverCrossedCrowns(staffs, heads, recoveredFilledFragmentHeads, rawHeadComponents,
                knownDownstems, closedEighthOwners, labels, gray, annotationGray, width, height);
        SplitBeamRecovery.recoverLedgerCrossings(staffs, heads, recoveredFilledFragmentHeads, measures, labels, gray, annotationGray, width, height);
        SplitBeamRecovery.recoverChordBand(staffs, heads, recoveredFilledFragmentHeads, symbolComponents, labels, gray, annotationGray, width, height);
        NarrowStackRecovery.recoverDoubleRailEnds(symbolComponents, heads, recoveredFilledFragmentHeads, staffs, gray, annotationGray, width, height);
        reservedHeads = MergedHeadGroups.tremoloEndpoints(pairedProbe, pairedComponents);
        MergedHeadGroups.recoverCompactFilledChords(staffs, heads, recoveredFilledFragmentHeads, symbolComponents,
                labels, gray, annotationGray, width, height, reservedHeads);
        NarrowStackRecovery.recoverNarrowStacks(labels, gray, annotationGray, width, height, staffs, heads, recoveredFilledFragmentHeads);
        PackedHeadRecovery.recoverPackedSpaces(labels, gray, annotationGray, width, height, staffs, heads, recoveredFilledFragmentHeads);
        HollowHeadEvidence.recoverOpenSeconds(labels, gray, annotationGray, width, height, staffs, symbolComponents, heads,
                reservedHeads, unlabelledHalfShafts, ruledHalfChordColumns);
        HollowChordRecovery.recoverIsolatedOpenHeads(labels, gray, annotationGray, width, height, staffs,
                symbolComponents, heads, unlabelledHalfShafts);
        ChordBeamSupport.recoverOpposedHeads(symbolComponents, heads, staffs, labels, gray, annotationGray, width, height);
        FragmentedHeadRecovery.recoverSymbolDyads(symbolComponents, heads, staffs, labels, gray, annotationGray, width, height,
                recoveredFilledFragmentHeads);
        ChordBeamSupport.recoverSignedChordMembers(symbolComponents, rawHeadComponents, clefOrKeyComponents, heads,
                recoveredFilledFragmentHeads, staffs, labels, gray, annotationGray, width, height);
        heads.addAll(BassDyadRecovery.recoverSymbolBassChordMembers(labels, gray, annotationGray, width, height, staffs, heads));
        closedTrebleDyads = DotRestOwnership.recoverClosedTrebleDyads(gray, annotationGray, width, height, staffs,
                measures, heads, recoveredFilledFragmentHeads, recoveredFadedHeads, recoveredSingleBeamHeads);
        OpeningStaffRecovery.removeDividerMasks(heads, measures, staffs, gray, annotationGray, width, height);
        printedValueRoutes = new java.util.IdentityHashMap<Component, PrintedValueDecision>();
        printedValueAdmissions = new java.util.IdentityHashMap<Component, List<String>>();
        openingLedgerOctave = new IdentityHashMap<Component, Component>();
        openingLowerLedgerNaturals = java.util.Collections.newSetFromMap(
                new IdentityHashMap<Component, Boolean>());
        detected = new ArrayList<>();

        bassLedgerRows = new IdentityHashMap<Component, NoteArticulationDetector.LedgerRows>();
        paleBassOwners = new IdentityHashMap<Component, Staff>();
        symbolCrosses = new IdentityHashMap<Component, int[]>();
        for (Staff staff : staffs) {
            for (var cross : SymbolCrossHeads.find(labels, gray, width, height, staff.top, staff.gap)) {
                int x = cross.x(), y = cross.y(), r = cross.radius();
                if (heads.stream().anyMatch(h -> Math.abs(h.centerX() - x) < r && Math.abs(h.centerY() - y) < r))
                    continue;
                // Allow the blank from the centre to a corner, retaining the full stem length test.
                Component seed = new Component(r * r * 2, x - r, x + r, y - r, y + r, x, y);
                int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, seed, staff.gap,
                        Math.round(staff.gap * .56f), 170, 9);
                if (stem == null) continue;
                symbolCrosses.put(seed, stem);
                heads.add(seed);
            }
        }
        retainedCrossHeads = new java.util.HashSet<>();
        closingLedgerSixths = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        ledgerQuarterTies = new IdentityHashMap<Component, Component>();
        printedCrossedDyads = new ArrayList<CrossedLedgerDyads>();
        upperLedgerTies = new IdentityHashMap<Component, Component>();
        ownedDoubleBeamEnds = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        sharedFlaggedLedgers = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        originalInk = annotationGray != null ? annotationGray : gray;
        illustrated = PrintedPageArtworkPolicy.hasDistributedImageTexture(originalInk, width, height);
        printedRuleStrokes = new java.util.HashSet<Component>();
        narrowSteps = NarrowStackRecovery.printedLedgerSteps(heads, staffs, gray, annotationGray, width, height, ruledHalfChordColumns);
        hookedHeads = new java.util.HashMap<Component, Float>();
        longLedgerSteps = SingleStaffRecovery.recoverLongLedgerStrip(heads,staffs,labels,gray,annotationGray,width,height);
        locallyResolved = staffs.stream().filter(staff -> staff.locallyResolvedFrame != null).toList();
        recoveredFrames = staffs.stream()
                .filter(staff -> staff.recoveredClosingFrame != null || staff.recoveredOpeningFrame != null
                        || staff.measuredTailFrame != null || staff.regionalPitchFrame != null).toList();
    }

    private boolean readHeads() {
        for (Component head : heads) new HeadReading(this, head).read();
        return true;
    }

    private void reconcileAccidentals() {
        if (!ownedDoubleBeamEnds.isEmpty())
            detected.replaceAll(note -> ownedDoubleBeamEnds.contains(note.head())
                    && note.event().beamCount() == 1 && note.event().kind() == ScoreNoteEvent.Kind.PITCHED
                    ? new DetectedNote(note.event().withBeamAndStem(2, note.event().stemDirection()),
                            note.head(), note.staffGap())
                    : note);
        HeaderMeterExclusions.removeSustainedRuleAliases(detected, gray, annotationGray, width, height);
        HeaderMeterExclusions.removeOpeningHeaderFragments(detected, measures, staffs, annotationGray == null ? gray : annotationGray,
                width, height);
        WrittenAccidentalSelection.removeOwnedSharpFragments(detected, writtenAccidentalChoices, labels, gray, width);
        WrittenAccidentalSelection.resolveNeighborAccidentals(detected, writtenAccidentalChoices, labels, gray, annotationGray, width, height);
        WrittenAccidentalSelection.resolveSharpCrossbars(detected, labels, gray, annotationGray, width, height);
        WrittenAccidentalSelection.removePrintedSharpFragments(detected, labels, gray, annotationGray, width, height);
        WrittenAccidentalSelection.reclaimPartialBeams(detected, gray, annotationGray, width, height);
        for (int i = detected.size() - 1; i >= 0; i--) {
            var note = detected.get(i);
            if (note.event().staffCount() == 2 && note.event().staffIndex() == 1
                    && note.event().positionInMeasure() == 0 && note.event().measureIndex() >= 0
                    && note.event().measureIndex() < measures.size()
                    && BassClefHeaders.pairedSignatureFragment(note.head(), measures.get(note.event().measureIndex()),
                            staffs, rawClefGlyphs, labels, gray, annotationGray, width, height))
                detected.remove(i);
        }
        BassClefHeaders.recoverMaskedOctaveBase(detected, labels, gray, annotationGray, width, height);
        AccidentalPitchEvidence.rejectPairedMeterBowls(detected, measures, gray, annotationGray, width, height);
        releases = PrintedReleaseRecovery.printedReleases(detected, measures, staffs, labels, gray, annotationGray, width, height);
        PairedPulseEvidence.compactChordInk(detected, measures, staffs, releases, labels, gray, annotationGray, width, height);
        BassLedgerEvidence.restoreLedgerColumns(detected, heads, staffs, measures, labels, gray, annotationGray, width, height);
        detected = DisplacedChordAlignment.alignDisplacedSeconds(detected, gray, width, height, separateAttacks, labels, annotationGray);
        detected = SingleShaftChords.reconcileSingleShaftChords(detected, labels, gray, annotationGray, width, height);
        StemAttachmentEvidence.alignBentThirds(narrowSteps.shareBeams(detected), dyadCuts, gray, annotationGray, width, height, staffs, physicalSplitCache);
        detected =
                PrintedClefChanges.applyPrintedClefs(
                        detected,
                        staffs,
                        clefOrKeyComponents,
                        labels,
                        gray,
                        annotationGray,
                        width,
                        height,
                        clefKeyMembers,
                        headerAccidentals,
                        paleBassOwners);

        SingleStaffRecovery.recoverScriptNaturals(detected, gray, annotationGray, width, height);
        historicFifths = SingleStaffRecovery.reviewSingleStaffOpening(detected, staffs, measures, labels, gray,
                annotationGray, width, height);
        historicFifths = HeaderHeadExclusions.croppedFifths(historicFifths, initialKeys, splitHeader, staffs, detected,
                gray, annotationGray, width, height);
        AccidentalState.applyLedgerOffsets(detected, staffs, labels, gray, width, height);
        detected.sort(
                Comparator.comparingInt((DetectedNote note) -> note.event().measureIndex())
                        .thenComparingDouble(note -> note.event().positionInMeasure())
                        .thenComparingInt(note -> note.event().staffIndex())
                        .thenComparingInt(note -> note.event().staffStep()));
        StemAttachmentEvidence.alignInclinedShafts(detected, separateAttacks, labels, gray, annotationGray, width, height);
        WrittenAccidentalSelection.confirmLevelBeams(detected, gray, annotationGray, width, height);
        EnsembleKeySignatures.resolveEnsembleFragments(detected, measures, labels, annotationGray, width, height);
        OpeningSignatureRuns.resolveMixedEndings(detected, labels, gray, annotationGray, width, height, knownDownstems);
        detected =
                ChordAccidentalEvidence.recoverCompactGraceAccidentals(
                        labels, gray, annotationGray, width, height, detected, localAccidentals,
                        heads, staffs, writtenAccidentalChoices);
        sharpFragments = StackedAccidentalEvidence.sharpFragmentsBesideBeamedSixths(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height);
        cancelledSharps = new IdentityHashMap<Component, Component>();
    }

    private void assignChordSigns() {
        beamedThirdNaturals = StackedAccidentalEvidence.naturalHeadsInBeamedThirds(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height,
                cancelledSharps);
        var newLowerSharps = new IdentityHashMap<Component, Component>();
        StackedAccidentalEvidence.recoverCompactNaturalSixths(detected, clefOrKeyComponents, clefKeyMembers,
                gray, annotationGray, width, height, beamedThirdNaturals, newLowerSharps);
        sharpFragments.putAll(newLowerSharps);
        sharpFragments.putAll(cancelledSharps);
        var dividerSharps = StackedAccidentalEvidence.dividerJoinedLowerSharps(
                detected, clefOrKeyComponents, clefKeyMembers, staffs, measures,
                gray, annotationGray, width, height);
        sharpFragments.putAll(dividerSharps);
        var staggeredSharps = StackedAccidentalEvidence.staggeredSharpsOnBeamedSixths(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height);
        sharpFragments.putAll(staggeredSharps);
        sharpFragments.forEach((head, glyph) -> writtenAccidentalChoices.put(head,
                new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_SHARP, glyph, head, 1, 1, false,
                        cancelledSharps.containsKey(head))));

        flatBowls = StackedAccidentalEvidence.flatBowlsUnderBeamedSixths(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height,
                beamedThirdNaturals);
        StackedAccidentalEvidence.addFlatBowlsOnBeamedThirds(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height, flatBowls);
        var pairedFlats = StackedAccidentalEvidence.joinedFlatBowlsOnBeamedSixths(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height);
        var dyadSharps = new IdentityHashMap<Component, Component>();
        StackedAccidentalEvidence.addOpeningDyadSigns(detected, rawClefGlyphs, clefKeyMembers, initialKeys, headerAccidentals,
                writtenAccidentalChoices,
                labels, gray, annotationGray, width, height, pairedFlats, dyadSharps);
        sharpFragments.putAll(dyadSharps);
        dyadSharps.forEach((head, glyph) -> writtenAccidentalChoices.put(head,
                new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_SHARP, glyph, head, 1, 1, false)));
        flatBowls.putAll(pairedFlats);
        pairedFlats.forEach((head, glyph) -> writtenAccidentalChoices.put(head,
                new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_FLAT, glyph, head, 1, 1, false)));
        var lowerSharps = StackedAccidentalEvidence.recoverLowerSignsOnBeamedThirds(
                detected, clefKeyMembers, gray, annotationGray, width, height, flatBowls, beamedThirdNaturals);
        sharpFragments.putAll(lowerSharps);
        var upperFlatsBesideNatural = StackedAccidentalEvidence.upperFlatsAboveNaturalOnSixths(
                detected, clefOrKeyComponents, clefKeyMembers, gray, annotationGray, width, height);
        flatBowls.putAll(upperFlatsBesideNatural);
        upperFlatsBesideNatural.forEach((head, glyph) -> writtenAccidentalChoices.put(head,
                new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_FLAT, glyph, head, 1, 1, false)));
        ownedDyadAccidentals = new IdentityHashMap<>(flatBowls);
        ownedDyadAccidentals.putAll(dyadSharps);
        ownedDyadAccidentals.putAll(lowerSharps);
        ownedDyadAccidentals.putAll(dividerSharps);
        ownedDyadAccidentals.putAll(staggeredSharps);
        ownedDyadAccidentals.putAll(cancelledSharps);
        ownedDyadAccidentals.putAll(newLowerSharps);
        for (var note : detected) {
            if (!closingLedgerSixths.contains(note.head())) continue;
            var pick = writtenAccidentalChoices.get(note.head());
            if (pick == null || pick.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || pick.ambiguous())
                continue;
            Component sharp = null;
            for (var candidate : originalAccidentalGlyphs) {
                if (!(candidate instanceof Component glyph) || clefKeyMembers.acceptedGlyph(glyph) == null
                        || !RemoteLedgerEvidence.provedClosingLedgerSharp(
                                gray, annotationGray, width, height, note.head(), glyph, note.staffGap())) continue;
                if (sharp != null) {
                    sharp = null;
                    break;
                }
                sharp = glyph;
            }
            if (sharp != null) ownedDyadAccidentals.put(note.head(), sharp);
        }
        recoveredInlineFlats = AccidentalPitchEvidence.recoverInlineSplitFlatBowls(
                detected, clefOrKeyComponents, writtenAccidentalChoices, labels, gray, annotationGray, width, height);
        recoveredInlineFlats.forEach((head, glyph) -> writtenAccidentalChoices.put(head,
                new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_FLAT, glyph, head,
                        1, 1, false)));
        accidentalInk.addAll(recoveredInlineFlats.values());
        CurvedFlagEvidence.detachPreMeterOpeningSharps(detected, writtenAccidentalChoices, measures, localAccidentals,
                labels, gray, annotationGray, width, height);
        CurvedFlagEvidence.resolveDisplacedSigns(detected, writtenAccidentalChoices, sourceProvedNaturals,
                labels, gray, annotationGray, width, height, recoveredThirdPartners);
        for (int i = 0; i < detected.size(); i++) {
            var note = detected.get(i);
            int accidental = note.event().writtenAccidental();
            if (historicFifths < 0 && accidental == ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                    && note.event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE
                    && note.event().staffStep() % 2 == 0
                    && PrintedCClef.boxedNatural(gray, width, height, note.head().centerX(), note.head().centerY(), note.staffGap())
                    && PrintedCClef.boxedNatural(annotationGray, width, height, note.head().centerX(), note.head().centerY(), note.staffGap())) {
                var event = note.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                detected.set(i, new DetectedNote(event, note.head(), note.staffGap()));
                continue;
            }
            if (note.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (note.event().articulations() & NoteOrnament.GRACE) != 0
                    || (accidental != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && accidental != ScoreNoteEvent.ACCIDENTAL_FLAT
                        && accidental != ScoreNoteEvent.ACCIDENTAL_SHARP)) continue;
            Component head = note.head();
            float gap = note.staffGap();
            int center = PrintedNaturalStrokes.find(gray, annotationGray, width, height,
                    head.centerX(), head.centerY(), gap);
            if (center < 0 && historicFifths != 0 && note.event().clefBottomDiatonic() == ScoreNoteEvent.CLEF_SOPRANO) {
                for (var sign : localAccidentals) {
                    var glyph = sign.component();
                    float distance = (head.centerX() - glyph.centerX()) / gap;
                    if (distance < .95f || distance > 1.55f || Math.abs(glyph.centerY() - head.centerY()) > .22f * gap
                            || glyph.maxY() - glyph.minY() < 1.35f * gap || glyph.maxY() - glyph.minY() > 1.9f * gap
                            || glyph.maxX() - glyph.minX() < .5f * gap || glyph.maxX() - glyph.minX() > .95f * gap) continue;
                    int x = Math.round(glyph.centerX()), y = Math.round(glyph.centerY());
                    if (PrintedCClef.squareNatural(gray, width, height, x, y, gap)
                            && PrintedCClef.squareNatural(annotationGray, width, height, x, y, gap)) {
                        center = x;
                        break;
                    }
                }
            }
            if (center < 0) continue;
            for (var mark : localAccidentals) {
                Component glyph = mark.component();
                if (Math.abs(glyph.centerX() - center) > .38f * gap
                        || Math.abs(glyph.centerY() - head.centerY()) > gap
                        || glyph.maxY() - glyph.minY() < gap
                        || glyph.maxX() - glyph.minX() > gap) continue;
                int natural = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                detected.set(i, new DetectedNote(note.event().withWrittenAccidental(natural), head, gap));
                writtenAccidentalChoices.put(head, new WrittenAccidentalChoice(
                        natural, glyph, head, 1, 1, false));
                break;
            }
        }
    }

    private void joinTiesAndDots() {
        printedAccidentalHeads = new ArrayList<>();
        for (DetectedNote note : detected)
            if (note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || beamedThirdNaturals.containsKey(note.head())
                    || sharpFragments.containsKey(note.head())
                    || flatBowls.containsKey(note.head())) printedAccidentalHeads.add(note.head());
        tieLabels = LedgerHeadRecovery.tieLabelsWithoutSlurHeads(labels, width, rejectedSlurHeads, heads);
        if (!recoveredShadedChordHeads.isEmpty()) {
            tieLabels = tieLabels.clone();
            for (Component head : recoveredShadedChordHeads)
                for (int y = head.minY(); y <= head.maxY(); y++)
                    for (int x = head.minX(); x <= head.maxX(); x++)
                        tieLabels[y * width + x] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        var tieInk = CurvedExitInk.withoutOwnedCurves(tieLabels, gray, curvedExits.marks());
        tieLabels = tieInk.labels();
        tieGray = tieInk.gray();
        accidentalCarryOwners = new IdentityHashMap<Component, Component>();
        AccidentalState.resolveDisplacedLedgerSharps(detected, gray, annotationGray, width, height);
        NarrowStackRecovery.resolveLongNaturals(detected, gray, annotationGray, width, height);
        tieSources = new IdentityHashMap<Component, Component>();
        var changingStaffTieSources = new IdentityHashMap<Component, Component>();
        var withTies = TieContinuationAnalysis.markTieContinuations(
                tieLabels, tieGray, width, height,
                LedgerShaftOwnership.restoreUpperLedgerTiePitches(AccidentalState.removeSplitDuplicates(detected), upperLedgerTies, ledgerQuarterTies),
                staffs, gray, annotationGray, ledgerQuarterTies, tieSources,
                AccidentalState.recoveredThirdFlatInk(recoveredThirdPartners, writtenAccidentalChoices, clefKeyMembers),
                changingStaffTieSources, tieBraces);
        StackedHeadSplitting.retainCompactMiddleTies(withTies, compactChords, compactMiddleBows, tieSources);
        joined = AccidentalState.applyAccidentalState(
                withTies, beamedThirdNaturals.keySet(), sharpFragments.keySet(), flatBowls.keySet(),
                accidentalCarryOwners, changingStaffTieSources);
        GraceNoteOwnership.retainSlurredLedgerLeads(joined, rawHeadComponents, measures, gray, annotationGray,
                width, height, paleOpeningGraceHeads);
        GraceNoteOwnership.separateLedgerFragments(joined, gray, annotationGray, width, height);
        closingRests = RestTailOwnership.ownClosedStaffRestTails(
                joined, heads, staffs, measures, labels, annotationGray, gray, width, height);
        StackedHeadSplitting.logHeadCoverage(staffs, rawHeadComponents, headComponents, heads, demotedDotHeads, joined);
        result = new ArrayList<>(joined.size());
        for (DetectedNote note : joined) result.add(note.event());
        List<ScoreNoteEvent> notation =
                TripletRhythmDetector.withoutNumeralHeads(result, measures, gray, annotationGray, width, height);
        if (notation.size() != result.size()) {
            for (DetectedNote note : joined)
                if (!notation.contains(note.event())) heads.remove(note.head());
            joined.removeIf(note -> !notation.contains(note.event()));
            result.clear();
            result.addAll(notation);
        }
        LedgerSpaceOwnership.markDottedChordPrefixes(gray, annotationGray, width, height, joined, result);
        LedgerSpaceOwnership.markOpeningGraceSlurs(gray, annotationGray, width, height, joined, result, recoveredSlashedHeads);
        restStaffs = new ArrayList<>();
        for (Staff staff : staffs) {
            StaffPitchTrack restTrack = staff.pitchTrack;
            if (restTrack == null && staff.pitchSlope != 0)
                restTrack =
                        StaffPitchTrack.linear(
                                width, staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
            restStaffs.add(
                    new SixteenthRestDetector.Staff(
                            staff.pitchBottom - staff.pitchGap * 4,
                            staff.pitchBottom,
                            staff.pitchGap,
                            staff.index,
                            staff.count,
                            restTrack));
        }
        rests = RestPlacement.detectOwnedRests(labels, gray, annotationGray, width, height, measures, staffs, restStaffs, result, joined, restHeadOrigins);
        // Small stemless model heads can be augmentation dots of an independently
        // recognized rest. Re-read those dots without letting the mistaken head
        // claim ownership, but require the same rest to have survived the first pass.
        restOwnership =
                StemSlashEvidence.compactPrefixRestOwnership(labels, gray, width, height, joined);
        compactDots = new ArrayList<>();
        verifiedBodies = new ArrayList<>();
        restBodyHeads = new ArrayList<>();
        for (DetectedNote note : joined) {
            Component h = note.head();
            float gap = note.staffGap();
            if (gray == null || note.event().kind() == ScoreNoteEvent.Kind.UNPITCHED
                    || ScoreNoteTiming.grace(note.event())
                    || recoveredCreaseGraces.containsKey(h) || NarrowStackRecovery.alignedThirds(joined, note, labels, width)
                    || NarrowStackRecovery.risingPairMember(joined, note, labels, gray, annotationGray, width, height)) continue;
            int[] stem = attachedRawStem(gray, width, height, h, gap);
            if (stem == null
                    && h.maxX() - h.minX() + 1 <= gap * .7f
                    && h.maxY() - h.minY() + 1 <= gap * .7f
                    && h.area() <= gap * gap * .32f) compactDots.add(note);
            // The zigzag body can generate a larger prediction than an
            // augmentation dot. Its complete raw shape supplies separate
            // evidence, so do not make it pass the tiny-dot size gate.
            // A quarter-rest zigzag can resemble a stem when several blank
            // rows are bridged. Preserve continuous stems, but let complete
            // rest recognition adjudicate a compact head on that broken path.
            if (h.maxX() - h.minX() + 1 <= gap * 1.25f
                    && h.maxY() - h.minY() + 1 <= gap * 1.05f
                    && h.area() <= gap * gap * .65f
                    && (stem == null
                            || StemAttachmentEvidence.attachedRawStem(gray, width, height, h, gap, 1) == null
                            || QuarterRestRasterEvidence.compactTail(
                                    h.maxX() - h.minX() + 1, h.maxY() - h.minY() + 1, h.area(), gap)))
                if (!SplitBeamRecovery.throughDoubleBeam(gray, width, height, Math.round(h.centerX()), Math.round(h.centerY()), gap)
                        || !SplitBeamRecovery.throughDoubleBeam(annotationGray, width, height, Math.round(h.centerX()), Math.round(h.centerY()), gap))
                    restBodyHeads.add(note);
        }
    }

    private void resolveCompactDots() {
        if (!compactDots.isEmpty() || !restBodyHeads.isEmpty()) {
            List<ScoreNoteEvent> owners = new ArrayList<>(result);
            for (DetectedNote note : compactDots) owners.remove(note.event());
            for (DetectedNote note : restBodyHeads) owners.remove(note.event());
            var evidence =
                    SixteenthRestDetector.detectWithDots(
                            gray,
                            width,
                            height,
                            measures,
                            restStaffs,
                            RestPlacement.restOriginNotes(owners, joined, restHeadOrigins),
                            RestPlacement.rawWholeRestDirections(
                                    owners,
                                    joined,
                                    staffs,
                                    restStaffs,
                                    measures,
                                    labels,
                                    gray,
                                    width,
                                    height));
            List<DetectedNote> removed = new ArrayList<>();
            var fadedUpStemBudget = new FadedUpStemNoteSupport.Budget(262144);
            var fadedDownStemBudget = new FadedUpStemNoteSupport.Budget(262144);
            // An independently recognized complete quarter-rest body can
            // establish ownership even when its false head blocked the first
            // pass. Continuous stems remain excluded from the body candidates.
            for (DetectedNote note : restBodyHeads)
                for (ScoreRestEvent rest : evidence.rests()) {
                    if (rest.durationBeats() < .25
                            || rest.durationBeats() > 1.75
                            || rest.measureIndex() != note.event().measureIndex()
                            || rest.staffIndex() != note.event().staffIndex()
                            || rest.staffCount() != note.event().staffCount()) continue;
                    // Only the newly admitted continuous-stem compact-tail path needs the
                    // deep polyphonic placement guard. Preserve legacy stemless eighth rests.
                    if (rest.durationBeats() < 1
                            && attachedRawStem(gray, width, height, note.head(), note.staffGap())
                                    != null
                            && StemAttachmentEvidence.attachedRawStem(gray, width, height, note.head(), note.staffGap(), 1)
                                    != null) {
                        Staff bodyStaff = nearestHeadStaff(staffs, note.head().centerY());
                        if (bodyStaff == null
                                || rest.pageY() * height - rest.pageHeight() * height * .5f
                                        <= bodyStaff.bottom + note.staffGap() * .3f) continue;
                    }
                    MeasureRegion region = measures.get(rest.measureIndex());
                    float x =
                            (region.left()
                                            + rest.positionInMeasure()
                                                    * (region.right() - region.left()))
                                    * width;
                    if (Math.abs(x - note.head().centerX())
                                    <= note.staffGap() * (rest.durationBeats() < 1 ? .5f : .4f)
                            && Math.abs(rest.pageY() * height - note.head().centerY())
                                    <= rest.pageHeight() * height * .5f) {
                        // A compact note's own returning flag can be mislabeled as an eighth-rest hook.
                        if (rest.durationBeats() <= .5f && note.event().beamCount() == 1
                                && annotationGray != null
                                && ShortDownstemGrace.provesUpstem(gray, width, height,
                                        note.head().centerX(), note.head().centerY(), note.staffGap())
                                && ShortDownstemGrace.provesUpstem(annotationGray, width, height,
                                        note.head().centerX(), note.head().centerY(), note.staffGap())) continue;
                        // A separately supported upward note shaft contradicts a short rest's
                        // descending bulb/tail. Preserve this admitted head; infer no raster ink.
                        if (rest.durationBeats() < 1f
                                && FadedUpStemNoteSupport.proves(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        note.head().minX(),
                                        note.head().minY(),
                                        note.head().maxX(),
                                        note.head().maxY(),
                                        note.staffGap(),
                                        fadedUpStemBudget)) continue;
                        if (rest.durationBeats() < 1f
                                && FadedUpStemNoteSupport.provesDownStemEndingInBeam(
                                        labels, gray, width, height, note.head().minX(), note.head().minY(),
                                        note.head().maxX(), note.head().maxY(), note.staffGap(), fadedDownStemBudget)
                                && (annotationGray == gray || FadedUpStemNoteSupport.provesDownStemEndingInBeam(
                                        labels, annotationGray, width, height, note.head().minX(), note.head().minY(),
                                        note.head().maxX(), note.head().maxY(), note.staffGap(), fadedDownStemBudget)
                                    || note.event().beamCount() > 0 && FadedUpStemNoteSupport.provesFadedDownStemBeamJoin(
                                        labels, annotationGray, width, height, note.head().minX(), note.head().minY(),
                                        note.head().maxX(), note.head().maxY(), note.staffGap(), fadedDownStemBudget))) continue;
                        // A short admitted shaft can still end in an independently owned rail.
                        if (rest.durationBeats() < 1f
                                && note.event().beamCount() == 1
                                && note.event().visualSize() == ScoreNoteEvent.VisualSize.FULL
                                && !note.event().crossStaffBeam()
                                && attachedRawStem(gray, width, height, note.head(), note.staffGap())
                                        == null) {
                            int[] shortShaft = attachedRawStem(
                                    gray, width, height, note.head(), note.staffGap() * .65f);
                            boolean ownedRail = false;
                            if (shortShaft != null)
                                for (DetectedNote peer : joined) {
                                    if (peer == note || peer.event().beamCount() != 1
                                            || peer.event().visualSize() != ScoreNoteEvent.VisualSize.FULL
                                            || peer.event().crossStaffBeam()
                                            || peer.event().measureIndex() != note.event().measureIndex()
                                            || peer.event().staffIndex() != note.event().staffIndex()
                                            || peer.event().staffCount() != note.event().staffCount()
                                            || Math.abs(peer.staffGap() - note.staffGap()) > note.staffGap() * .1f)
                                        continue;
                                    if (ShortStemSingleBeamSupport.proves(
                                            labels, gray, width, height,
                                            new ShortStemSingleBeamSupport.Head(
                                                    note.head().minX(), note.head().minY(),
                                                    note.head().maxX(), note.head().maxY(), note.head().centerY()),
                                            shortShaft,
                                            new ShortStemSingleBeamSupport.Head(
                                                    peer.head().minX(), peer.head().minY(),
                                                    peer.head().maxX(), peer.head().maxY(), peer.head().centerY()),
                                            attachedRawStem(gray, width, height, peer.head(), peer.staffGap()),
                                            note.staffGap())) {
                                        ownedRail = true;
                                        break;
                                    }
                                }
                            if (ownedRail) continue;
                        }
                        // Narrow independently printed downshaft segments on both sides of a
                        // staff crossing outweigh a short-rest label at the same head.
                        if (rest.durationBeats() <= .5f && note.event().stemDirection() == 0
                                && note.event().beamCount() == 0
                                && FadedUpStemNoteSupport.provesShortDownStemThroughStaff(
                                        labels, gray, annotationGray, width, height,
                                        note.head().minX(), note.head().minY(), note.head().maxX(), note.head().maxY(),
                                        note.head().centerY(), note.staffGap())) continue;
                        if (rest.durationBeats() <= .5f && note.event().beamCount() >= 2
                                && FadedUpStemNoteSupport.provesDiagonalDownshaftToRail(
                                        gray, annotationGray, width, height,
                                        note.head().minX(), note.head().minY(), note.head().maxX(), note.head().maxY(),
                                        note.staffGap())) continue;
                        if (restOwnership.mayRemove(note.head())) {
                            removed.add(note);
                            verifiedBodies.add(rest);
                        }
                        break;
                    }
                }
            for (DetectedNote note : compactDots)
                for (var dot : evidence.dots()) {
                    ScoreRestEvent parent = dot.rest();
                    if (parent.measureIndex() != note.event().measureIndex()
                            || parent.staffIndex() != note.event().staffIndex()
                            || parent.staffCount() != note.event().staffCount()
                            || Math.abs(dot.x() - note.head().centerX()) > note.staffGap() * .3f
                            || Math.abs(dot.y() - note.head().centerY()) > note.staffGap() * .3f)
                        continue;
                    boolean verified =
                            verifiedBodies.contains(parent)
                                    || rests.stream()
                                            .anyMatch(
                                                    rest ->
                                                            rest.measureIndex()
                                                                            == parent.measureIndex()
                                                                    && rest.staffIndex()
                                                                            == parent.staffIndex()
                                                                    && rest.staffCount()
                                                                            == parent.staffCount()
                                                                    && Math.abs(
                                                                                    rest
                                                                                                    .positionInMeasure()
                                                                                            - parent
                                                                                                    .positionInMeasure())
                                                                            < .005f
                                                                    && Math.abs(
                                                                                    rest.pageY()
                                                                                            - parent
                                                                                                    .pageY())
                                                                            < .005f);
                    if (verified) {
                        if (restOwnership.mayRemove(note.head())) removed.add(note);
                        break;
                    }
                }
            if (!removed.isEmpty()) {
                joined.removeAll(removed);
                for (DetectedNote note : removed) {
                    result.remove(note.event());
                    heads.remove(note.head());
                }
                rests = RestPlacement.detectOwnedRests(labels, gray, annotationGray, width, height, measures, staffs, restStaffs, result, joined, restHeadOrigins);
            }
        }
    }

    private void assembleRestEvidence() {
        if (!closingRests.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var proof : closingRests) {
                var bar = measures.get(proof.measureIndex());
                float span = (bar.right() - bar.left()) * width;
                float tolerance = proof.pageHeight() * height * .23f;
                rests.removeIf(rest -> rest.measureIndex() == proof.measureIndex() && rest.staffCount() == 1
                        && Math.abs(rest.positionInMeasure() - proof.positionInMeasure()) * span < tolerance
                        && Math.abs(rest.pageY() - proof.pageY()) * height < tolerance);
                int insertion = 0;
                while (insertion < rests.size()) {
                    var next = rests.get(insertion);
                    if (next.measureIndex() > proof.measureIndex()
                            || next.measureIndex() == proof.measureIndex()
                                    && next.positionInMeasure() > proof.positionInMeasure()) break;
                    insertion++;
                }
                rests.add(insertion, proof);
            }
        }
        rests = SingleStaffRecovery.separateWriting(rests, restOwnership, joined, result, heads, measures, gray, annotationGray, width, height);
        rests = CrossedChordRecovery.recoverTerminalHookRest(rests, restBodyHeads, restOwnership, joined,
                result, heads, measures, gray, annotationGray, width, height);
        rests = BassLedgerEvidence.recoverOpposedHookQuarterRests(rests, restBodyHeads, restOwnership, joined,
                result, heads, measures, labels, gray, annotationGray, width, height);
        var quarterPairs = BeamedHeadQuarterRests.pairedUpperRests(
                result, rests, measures, restStaffs, gray, annotationGray, width, height);
        if (!quarterPairs.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var pair : quarterPairs) {
                if (pair.alias() != null) {
                    int i = result.indexOf(pair.alias());
                    if (i < 0 || i >= joined.size() || joined.get(i).event() != pair.alias()
                            || !restOwnership.mayRemove(joined.get(i).head())) continue;
                    heads.remove(joined.remove(i).head());
                    result.remove(i);
                }
                rests.add(pair.first());
                rests.add(pair.second());
            }
        }
        rests = StemAttachmentEvidence.rawDyadEntrances(rests, joined, dyadCuts, measures, gray, annotationGray, width, height);
        rests = StemSlashEvidence.leadingRestTurns(joined, result, heads, rests, restOwnership, gray, annotationGray, width, height);
        rests = StemSlashEvidence.repeatedHeavyTurns(joined, result, heads, rests, restOwnership, gray, annotationGray, width, height);
        // A local match can be the second witness required by repeatedHeavyTurns.
        rests = BassLedgerEvidence.remainingQuarterTurns(joined, result, heads, rests, restOwnership, gray, annotationGray, width, height);
        // Let repeated turns corroborate one another before a sustained voice
        // claims a lower turn that may be the only other witness on the page.
        rests = SingleStaffRecovery.ensembleHooks(rests, restOwnership, joined, result, heads, measures, gray, annotationGray, width, height);
        var turns = new ArrayList<RepeatedQuarterRestTurns.Turn>();
        for (int i = 0; i < joined.size(); i++) {
            var note = joined.get(i);
            if (RepeatedQuarterRestTurns.possible(note.event(), note.head().area(), note.staffGap(),
                    accidentalCarryOwners.containsKey(note.head()))
                    && restOwnership.mayRemove(note.head()) && i < result.size() && note.event() == result.get(i))
                turns.add(new RepeatedQuarterRestTurns.Turn(
                        i, note.event(), note.head().centerX(), note.head().centerY(), note.staffGap()));
        }
        var repeatedTurns = RepeatedQuarterRestTurns.find(turns, rests, gray, annotationGray, width, height);
        if (!repeatedTurns.isEmpty()) {
            var remove = new java.util.BitSet();
            rests = new ArrayList<>(rests);
            for (var pair : repeatedTurns) {
                remove.set(pair.lower().index());
                remove.set(pair.upper().index());
                rests.add(pair.rest());
            }
            for (int i = remove.length() - 1; i >= 0; i = remove.previousSetBit(i - 1)) {
                heads.remove(joined.remove(i).head());
                result.remove(i);
            }
        }
        List<ScoreRestEvent> loweredLeadingRests = new ArrayList<>();
        if (gray != null) {
            var loweredRestAliases = new ArrayList<DetectedNote>();
            FlaggedDyadRests.pairedRestBulbs(joined, result, measures, rests, restOwnership, accidentalCarryOwners,
                    loweredRestAliases, loweredLeadingRests, gray, annotationGray, width, height);
            for (DetectedNote note : joined) {
                if (loweredRestAliases.contains(note)) continue;
                Component head = note.head();
                float gap = note.staffGap();
                var event = note.event();
                if (event.staffCount() == 1 && event.stemDirection() == 0
                        && (event.staffStep() >= 3 && event.staffStep() <= 6)
                        && !accidentalCarryOwners.containsKey(head)
                        && restOwnership.mayRemove(head)) {
                    var bulb = FlaggedDyadRests.dyadBulbRest(note, joined, measures, rests, gray, annotationGray, width, height);
                    if (bulb != null) {
                        loweredRestAliases.add(note);
                        loweredLeadingRests.addAll(bulb);
                        continue;
                    }
                }
                if (event.kind() != ScoreNoteEvent.Kind.PITCHED || event.beamCount() != 1
                        || event.crossStaffBeam() || head.maxX() - head.minX() + 1 > gap * .85f
                        || head.maxY() - head.minY() + 1 > gap * .85f || head.area() > gap * gap * .45f
                        || !restOwnership.mayRemove(head)
                        || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
                for (var staff : restStaffs) {
                    if (staff.index() != event.staffIndex() || staff.count() != event.staffCount()) continue;
                    var rest = Math.abs(staff.bottom() - head.centerY()) <= gap * 1.3f
                            ? PrintedEighthRestRecovery.loweredLeadingEighth(
                                    gray, width, height, measures, result, staff, event, head.centerX())
                            : PrintedEighthRestRecovery.openingBulb(gray, annotationGray, width, height,
                                    measures, result, rests, staff, event, head.centerX());
                    if (rest == null) continue;
                    loweredRestAliases.add(note);
                    loweredLeadingRests.add(rest);
                    break;
                }
            }
            if (!loweredLeadingRests.isEmpty() || !loweredRestAliases.isEmpty()) {
                joined.removeAll(loweredRestAliases);
                for (DetectedNote note : loweredRestAliases) {
                    result.remove(note.event());
                    heads.remove(note.head());
                }
                rests = new ArrayList<>(rests);
                rests.addAll(loweredLeadingRests);
            }
        }
        if (!verifiedBodies.isEmpty()) verifiedBodies.retainAll(rests);
        List<ScoreKeyChange> inferredKeys =
                KeySignatureChanges.detectKeyChangesWithHeaders(
                        labels,
                        gray,
                        gray,
                        width,
                        height,
                        measures,
                        staffs,
                        accidentalCandidates,
                        joined.stream()
                                .map(n -> n.head())
                                .collect(java.util.stream.Collectors.toList()),
                        null,
                        rawCourtesy,
                        annotationGray,
                        null, null, verifiedBodies);
        keyChanges = inferredKeys.isEmpty() && historicFifths != 0 ? List.of(new ScoreKeyChange(0, historicFifths)) : inferredKeys;
        resolvedHeads =
                joined.stream().map(n -> n.head()).collect(java.util.stream.Collectors.toList());
        if (gray != null && annotationGray != null && annotationGray.length == gray.length)
            rests = rests.stream()
                    .filter(rest -> !InlineSharpEvidence.headerAccidentalOwnsRest(rest, measures, headerAccidentals, width, height)
                            && !BassClefHeaders.pairedMeterOwnsOpeningRest(
                                    rest, measures, staffs, labels, gray, annotationGray, width, height)
                            && !KeySignatureChanges.printedHeaderOwnsQuarterRest(
                            rest, measures, staffs, headerAccidentals, gray, annotationGray, width, height)
                            && !HeaderMeterInk.inlineCueClefOwnsClosingRest(
                                    rest, measures, staffs, result, gray, annotationGray, width, height)
                            && !InlineSharpEvidence.flatHeaderOwnsRest(
                                    rest, measures, keyChanges, result, gray, annotationGray, width, height)
                            && !InlineSharpEvidence.bassHeaderOwnsShortRest(
                                    rest, measures, staffs, rawClefGlyphs, result, gray, annotationGray, width, height)
                            && !HeaderMeterInk.commonTimeHeaderOwnsEighthRest(
                                    rest, measures, staffs, joined, labels, gray, annotationGray, width, height)
                            && !InlineSharpEvidence.chordFlatsOwnRest(rest, measures, joined, writtenAccidentalChoices,
                                    labels, gray, annotationGray, width, height)
                            && !InlineSharpEvidence.printedSharpOwnsSixteenthRest(
                                    rest, measures, joined, labels, gray, annotationGray, width, height))
                    .toList();
        rests = RestCompetingGlyphs.remove(
                rests, result, measures, labels, gray, annotationGray, width, height);
        rests = BeamedNaturalRestOwnership.remove(
                rests, result, measures, labels, gray, annotationGray, width, height);
        rests = LeadingGraceRests.recover(rests, measures, restStaffs, result, () -> {
            var flags = new ArrayList<>(result);
            GraceNoteOwnership.markGraceHeads(labels, gray, width, height, joined, flags, annotationGray);
            DotRestOwnership.markPaleBassChordGraces(joined, flags, paleBassRoots, gray, annotationGray, width, height);
            GraceNoteOwnership.markClosedGraceTriples(labels, gray, annotationGray, width, height, joined, flags);
            return flags;
        }, labels, gray, annotationGray, width, height);
        rests = FadedBeamEvidence.addSplitQuarters(rests, splitQuarters);
        rests = FadedBeamEvidence.alignedPickupRest(rests, result, measures, restStaffs, labels, gray, annotationGray, width, height);
        rests = FadedBeamEvidence.recoverOpeningQuarterRest(annotationGray == null ? gray : annotationGray, width, height,
                measures, restStaffs, result, rests);
        rests = FadedBeamEvidence.recoverPairedOpeningQuarterRest(
                annotationGray == null ? gray : annotationGray, width, height,
                measures, restStaffs, result, rests);
        rests = PrintedEighthRestRecovery.recoverAlignedDottedEighths(rests, result, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = SixteenthRestDetector.recoverLocallyFramedEighths(rests, result, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        if (!dottedHollowChordHeads.isEmpty()) {
            var distinctRests = new ArrayList<ScoreRestEvent>(rests.size());
            for (var rest : rests)
                if (!HollowChordRecovery.dottedHollowChordOwnsRest(rest, joined, dottedHollowChordHeads.keySet(), measures,
                        gray, annotationGray, width, height)) distinctRests.add(rest);
            rests = distinctRests;
        }
        if (illustrated)
            rests = SixteenthRestDetector.reconcileIllustratedRests(
                    rests, gray, originalInk, width, height, measures, restStaffs, result);
        rests = RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                rests, result, measures, restStaffs, gray, annotationGray, width, height);
        rests = RepeatedPianoRestAliases.remove(
                rests, measures, restStaffs, gray, annotationGray, width, height);
        dyadRestFrames = new IdentityHashMap<Component, DyadRestPlacement>();
        rests = FlaggedDyadRests.openingDyadRests(rests, result, joined, heads, restOwnership, accidentalCarryOwners,
                measures, labels, gray, annotationGray, width, height, dyadRestFrames);
    }

    private void recoverMissingRests() {
        rests = RawBeamedTwoBulbRests.recoverBarlineSixteenths(
                rests, result, measures, gray, annotationGray, width, height);
        rests = RawBeamedTwoBulbRests.recoverCompactBeamRests(
                rests, result, measures, restStaffs, labels, gray, annotationGray, width, height);
        rests = SixteenthRestDetector.recoverClosingHalfRests(rests, result, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = SixteenthRestDetector.recoverClosingQuarterRests(rests, result, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, result, measures,
                gray, annotationGray, width, height);
        closingQuarterPairs = SixteenthRestDetector.recoverClosingQuarterRestPair(
                rests, result, measures, restStaffs, labels, gray, annotationGray, width, height,
                PrintedStaffDiscovery.crossedClosingBassQuarters(joined, measures, gray, annotationGray, width, height));
        rests = closingQuarterPairs.rests();
        rests = ScriptHeader.withoutSignatureRests(rests, restStaffs, measures, gray, annotationGray, width, height);
        upperChordRests = CrossedChordRecovery.recoverRaisedChordOwnership(
                rests, result, joined, heads, measures, restStaffs, labels, gray, annotationGray, width, height);
        raisedClosingQuarters = SixteenthRestDetector.recoverRaisedClosingQuarterRests(
                rests, result, measures, restStaffs, labels, gray, annotationGray, width, height);
        if (!recoveredInlineFlats.isEmpty())
            rests = rests.stream().filter(rest -> !AccidentalPitchEvidence.inlineSplitFlatOwnsEighthRest(
                    rest, measures, joined, recoveredInlineFlats, width, height)).toList();
        if (!openingLowerLedgerNaturals.isEmpty())
            rests = rests.stream().filter(rest -> !LedgerPitchCorrection.openingLowerLedgerNaturalOwnsRest(
                    rest, joined, openingLowerLedgerNaturals, measures, width, height)).toList();
        if (rests.stream().anyMatch(r -> r.staffIndex() == 0 && r.staffCount() == 2 && r.durationBeats() == 1))
            rests = rests.stream().filter(rest -> !LedgerLineEvidence.bassNaturalOwnsQuarter(rest, joined, measures,
                    gray, annotationGray, width, height)).toList();
        var silhouettes = StaffRestSilhouette.find(
                result, rests, measures, restStaffs, gray, annotationGray, width, height);
        if (!silhouettes.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var claim : silhouettes) {
                var aliases = joined.stream().filter(d -> claim.owns(d.event())).toList();
                if (aliases.size() != claim.aliases().size()
                        || aliases.stream().anyMatch(d -> !restOwnership.mayRemove(d.head())
                                || attachedRawStem(gray, width, height, d.head(), d.staffGap()) != null
                                || FlaggedDyadRails.restHasIndependentStem(d, joined, gray, annotationGray, width, height))) continue;
                for (var alias : aliases) {
                    joined.remove(alias);
                    heads.remove(alias.head());
                    result.removeIf(event -> event == alias.event());
                }
                rests.add(claim.rest());
            }
        }
        var exchanges = PrintedEighthRestRecovery.exchanges(
                result, rests, measures, restStaffs, gray, annotationGray, width, height);
        if (!exchanges.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var exchange : exchanges) {
                if (exchange.alias() != null) {
                    var alias = joined.stream().filter(n -> n.event() == exchange.alias()).findFirst().orElse(null);
                    if (alias == null || !restOwnership.mayRemove(alias.head())) continue;
                    joined.remove(alias);
                    heads.remove(alias.head());
                    result.remove(alias.event());
                }
                rests.add(exchange.rest());
            }
        }
        rests = PrintedEighthRestRecovery.withoutAttachedFlags(
                rests, result, measures, restStaffs, gray, annotationGray, width, height);
        rests = FlaggedDyadRests.reconcileDyadRestValues(joined, measures, rests, labels, gray, annotationGray, width, height);
        StemSlashEvidence.registeredQuarterColumns(joined, result, heads, rests, restOwnership, gray, annotationGray, width, height);
        withRests = new ArrayList<>();
    }

    private void resolveNoteVoices() {
        for (DetectedNote note : joined) {
            ScoreNoteEvent event = note.event();
            Staff restOwner = staffForHead(labels, gray, width, height, staffs, note.head());
            float[] restFrame =
                    restOwner.pitchTrack == null
                            ? new float[] {restOwner.bottom, restOwner.gap}
                            : restOwner.pitchTrack.at(note.head().centerX());
            float restMiddle = restFrame[0] - 2 * restFrame[1];
            var dyadFrame = dyadRestFrames.isEmpty() ? null : dyadRestFrames.get(note.head());
            int[] voiceStem = attachedRawStem(gray, width, height, note.head(), note.staffGap());
            int voiceDirection = voiceStem == null ? 0 : voiceStem[2];
            float next = 1.01f;
            for (ScoreNoteEvent other : result)
                if (other.measureIndex() == event.measureIndex()
                        && other.staffIndex() == event.staffIndex()
                        && other.staffCount() == event.staffCount()
                        && other.positionInMeasure() > event.positionInMeasure() + .018f)
                    next = Math.min(next, other.positionInMeasure());
            float silence = 0;
            for (var chordRest : upperChordRests)
                if (chordRest.chord().contains(event)) silence += (float) chordRest.rest().durationBeats();
            // The raised-rest detector already verified this dotted rhythm and
            // ruled out competing rests on the same staff. Other bars cannot erase its dot.
            boolean dottedLead = false;
            for (var closing : raisedClosingQuarters) {
                if (closing.attack().equals(event)) silence += (float) closing.rest().durationBeats();
                if (event.equals(closing.dottedLead())) dottedLead = true;
            }
            boolean hasSixteenthRest = false;
            for (ScoreRestEvent rest : rests)
                if (rest.measureIndex() == event.measureIndex()
                        && rest.staffIndex() == event.staffIndex()
                        && rest.staffCount() == event.staffCount()
                        && (StaffHeadAssignment.restSharesStemVoice(
                                        restOwner, rest, measures, width, height, restMiddle,
                                        note.staffGap(), voiceDirection)
                                || dyadFrame != null && dyadFrame.sharesVoice(rest, height, voiceDirection)
                                || BeamedRestVoice.owns(
                                        rest,
                                        event,
                                        result,
                                        measures.get(event.measureIndex()),
                                        gray,
                                        width,
                                        height,
                                        note.staffGap()))
                        && rest.positionInMeasure() > event.positionInMeasure()
                        && rest.positionInMeasure() < next
                        && WrittenRestAttackOwnership.restIsSeparateAttack(
                                rest,
                                event,
                                result,
                                measures.get(event.measureIndex()),
                                gray,
                                width,
                                height,
                                note.staffGap())) {
                    silence += (float) rest.durationBeats();
                    hasSixteenthRest |= rest.durationBeats() == .25;
                }
            float leading = 0;
            boolean first =
                    result.stream()
                            .noneMatch(
                                    other ->
                                            other.measureIndex() == event.measureIndex()
                                                    && other.staffIndex() == event.staffIndex()
                                                    && other.staffCount() == event.staffCount()
                                                    && other.positionInMeasure()
                                                            < event.positionInMeasure() - .018f);
            if (first)
                for (ScoreRestEvent rest : rests)
                    if (rest.measureIndex() == event.measureIndex()
                            && rest.staffIndex() == event.staffIndex()
                            && rest.staffCount() == event.staffCount()
                            && (StaffHeadAssignment.restSharesStemVoice(
                                    restOwner, rest, measures, width, height, restMiddle,
                                    note.staffGap(), voiceDirection)
                                    || dyadFrame != null && dyadFrame.sharesVoice(rest, height, voiceDirection))
                            && rest.positionInMeasure() < event.positionInMeasure()
                            && WrittenRestAttackOwnership.restIsSeparateAttack(
                                    rest,
                                    event,
                                    result,
                                    measures.get(event.measureIndex()),
                                    gray,
                                    width,
                                    height,
                                    note.staffGap())) leading += (float) rest.durationBeats();
            // The first moving attack can follow a printed rest while another voice
            // already holds a half note in that rest's column.
            if (!first
                    && !ScoreNoteTiming.hasIndependentSustain(event)
                    && result.stream()
                            .noneMatch(
                                    other ->
                                            other.measureIndex() == event.measureIndex()
                                                    && other.staffIndex() == event.staffIndex()
                                                    && other.staffCount() == event.staffCount()
                                                    && other.positionInMeasure()
                                                            < event.positionInMeasure() - .018f
                                                    && !ScoreNoteTiming.hasIndependentSustain(
                                                            other))) {
                for (ScoreRestEvent rest : rests)
                    if (rest.measureIndex() == event.measureIndex()
                            && rest.staffIndex() == event.staffIndex()
                            && rest.staffCount() == event.staffCount()
                            && StaffHeadAssignment.restSharesStemVoice(
                                    restOwner, rest, measures, width, height, restMiddle,
                                    note.staffGap(), voiceDirection)
                            && rest.positionInMeasure() < event.positionInMeasure() - .018f
                            && WrittenRestAttackOwnership.restIsSeparateAttack(
                                    rest,
                                    event,
                                    result,
                                    measures.get(event.measureIndex()),
                                    gray,
                                    width,
                                    height,
                                    note.staffGap())
                            && result.stream()
                                    .anyMatch(
                                            other ->
                                                    other.measureIndex() == event.measureIndex()
                                                            && other.staffIndex()
                                                                    == event.staffIndex()
                                                            && other.staffCount()
                                                                    == event.staffCount()
                                                            && ScoreNoteTiming
                                                                    .hasIndependentSustain(other)
                                                            && Math.abs(
                                                                            other
                                                                                            .positionInMeasure()
                                                                                    - rest
                                                                                            .positionInMeasure())
                                                                    <= .018f))
                        leading += (float) rest.durationBeats();
            }
            int beams = event.beamCount();
            if (hasSixteenthRest && beams <= 2 && !ScoreNoteTiming.hasIndependentSustain(event)) {
                int flags = BassClefHeaders.rawDetachedFlags(gray, labels, width, height, note.head(), note.staffGap());
                if (flags > beams) beams = flags;
            }
            float dotValidationGap =
                    event.augmentationDots() > 0
                                    && (restOwner.printedPhase
                                            || restOwner.printedSlope
                                            || restOwner.pitchTrack != null)
                            ? RegionalPitchFrames.localStaffPitch(labels, gray, width, height, restOwner, note.head())[1]
                            : note.staffGap();
            withRests.add(
                    new ScoreNoteEvent(
                                    event.measureIndex(),
                                    event.positionInMeasure(),
                                    event.staffStep(),
                                    event.staffIndex(),
                                    event.staffCount(),
                                    event.pageY(),
                                    event.tiedFromPrevious(),
                                    dottedLead || HollowChordRecovery.retainsProvedChordDot(dottedHollowChordHeads.get(note.head()), event,
                                            rests, measures, accidentalInk, gray, annotationGray,
                                            width, height, dotValidationGap) ? 1 : DotRestOwnership.dotsOutsideRests(
                                            dotCandidates,
                                            note,
                                            rests,
                                            measures,
                                            gray,
                                            width,
                                            height,
                                            accidentalInk,
                                            event.unbeamedDurationBeats()
                                                            == ScoreNoteEvent.DURATION_HALF
                                                    ? LedgerPitchCorrection.lineDotAnchor(OpposedStemTips.halfChordDotAnchor(
                                                            labels, gray, width, height, note.head(),
                                                            resolvedHeads, note.staffGap()),
                                                            note.head(), event.staffStep(), gray, annotationGray,
                                                            width, height, dotValidationGap)
                                                    : event.unbeamedDurationBeats()
                                                                    == ScoreNoteEvent.DURATION_WHOLE
                                                            ? OpposedStemTips.wholeChordDotAnchor(
                                                                    labels,
                                                                    gray,
                                                                    width,
                                                                    height,
                                                                    note.head(),
                                                                    resolvedHeads,
                                                                    note.staffGap())
                                                            : note.head(),
                                            resolvedHeads,
                                            dotValidationGap,
                                            event.unbeamedDurationBeats()
                                                            == ScoreNoteEvent.DURATION_HALF
                                                    ? restOwner.pitchTrack == null
                                                            ? restOwner.pitchSlope
                                                            : (restOwner
                                                                                    .pitchTrack
                                                                                    .at(
                                                                                            note.head()
                                                                                                            .centerX()
                                                                                                    + dotValidationGap)[
                                                                                    0]
                                                                            - restOwner
                                                                                    .pitchTrack
                                                                                    .at(
                                                                                            note.head()
                                                                                                    .centerX())[
                                                                                    0])
                                                                    / dotValidationGap
                                                    : Float.NaN,
                                            restOwner.pitchTrack,
                                            beams == 0 && event.unbeamedDurationBeats() == 1
                                                    ? annotationGray : null),
                                    beams,
                                    event.writtenAccidental(),
                                    beams != event.beamCount() ? 0 : event.unbeamedDurationBeats(),
                                    event.tupletDivisor(),
                                    silence,
                                    event.articulations(),
                                    event.clefBottomDiatonic(),
                                    event.crossStaffBeam(),
                                    event.leadingRestBeats(),
                                    event.compactOpening(),
                                    event.octaveShift(),
                                    event.boundaryTies(),
                                    event.tupletNormalNotes())
                            .withStemDirection(event.stemDirection())
                            .withTupletRatio(event.tupletDivisor(), event.tupletNormalNotes())
                            .withLeadingRest(leading)
                            .withKind(event.kind())
                            .withVisualSize(event.visualSize())
                            .withHarmonicSemitones(event.harmonicSemitones())
                            .withOpenStringTouch(event.openStringTouch()));
        }
    }

    private void applyVoiceCorrections() {
        for (int i = 0; i < joined.size() && !closingQuarterPairs.crossedAttacks().isEmpty(); i++)
            if (closingQuarterPairs.crossedAttacks().contains(joined.get(i).event()))
                withRests.set(i, withRests.get(i).withCrossedBassQuarter());
        WrittenRestAttackOwnership.splitOpeningSilence(withRests, rests, index -> {
            var openingHead = joined.get(index);
            int[] shaft = attachedRawStem(gray, width, height, openingHead.head(), openingHead.staffGap());
            return shaft == null ? 0 : shaft[2];
        });
        if (!upperChordRests.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var chordRest : upperChordRests) rests.add(chordRest.rest());
        }
        if (!raisedClosingQuarters.isEmpty()) {
            rests = new ArrayList<>(rests);
            for (var closing : raisedClosingQuarters) rests.add(closing.rest());
        }
        // Rest exclusion revalidates dots beside individual ovals. A displaced
        // second still shares the surviving printed duration of its proved shaft.
        List<DetectedNote> validatedRhythms = new ArrayList<>(joined.size());
        for (int i = 0; i < joined.size(); i++)
            validatedRhythms.add(
                    new DetectedNote(withRests.get(i), joined.get(i).head(), joined.get(i).staffGap()));
        List<DetectedNote> chordRhythms =
                SingleShaftChords.reconcileSingleShaftChords(validatedRhythms, labels, gray, width, height);
        BassDyadRecovery.recoverRuleTouchingChordDots(chordRhythms, labels, gray, annotationGray, width, height);
        for (int i = 0; i < chordRhythms.size(); i++) withRests.set(i, chordRhythms.get(i).event());
        var beamletHeads = new ArrayList<OwnedTertiaryBeamlets.Head>(chordRhythms.size());
        for (int i = 0; i < chordRhythms.size(); i++) {
            var rhythm = chordRhythms.get(i);
            beamletHeads.add(new OwnedTertiaryBeamlets.Head(
                    i, rhythm.event(), rhythm.head().centerX(), rhythm.head().centerY(), rhythm.staffGap()));
        }
        OwnedTertiaryBeamlets.restoreDottedPairs(gray, annotationGray, width, height, beamletHeads, withRests);
        for (int index : OwnedTertiaryBeamlets.recoverSpacedUpwardTriples(
                gray, annotationGray, width, height, beamletHeads))
            withRests.set(index, withRests.get(index).withBeamDotsAndStem(3, 0, 1, 0));
        for (int index : OwnedTertiaryBeamlets.recover(gray, width, height, beamletHeads, measures)) {
            var e = withRests.get(index);
            withRests.set(index, new ScoreNoteEvent(
                    e.measureIndex(), e.positionInMeasure(), e.staffStep(), e.staffIndex(), e.staffCount(),
                    e.pageY(), e.tiedFromPrevious(), e.augmentationDots(), 3, e.writtenAccidental(),
                    e.unbeamedDurationBeats(), e.tupletDivisor(), e.followingRestBeats(), e.articulations(),
                    e.clefBottomDiatonic(), e.crossStaffBeam(), e.leadingRestBeats(), e.compactOpening(),
                    e.octaveShift(), e.boundaryTies(), e.tupletNormalNotes(), e.stemDirection(), e.kind(),
                    e.visualSize(), e.harmonicSemitones(), e.openStringTouch()));
        }
        List<NoteArticulationDetector.Anchor> anchors = new ArrayList<>();
        for (DetectedNote note : joined) {
            Staff owner = paleBassOwners.get(note.head());
            if (owner == null)
                owner = PrintedClefChanges.writtenHeadStaff(labels, gray, annotationGray, width, height, staffs, note);
            var ownedLedgers = bassLedgerRows.get(note.head());
            if (ownedLedgers == null && owner != null && owner.count == 2 && owner.index == 1
                    && note.event().staffStep() == 13 && note.event().beamCount() == 0
                    && note.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                    && RasterEvidence.sameRaster(gray, annotationGray) && gray != annotationGray) {
                float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, owner, note.head());
                float gap = frame[1];
                if (gap >= 12 && gap <= 26 && FilledHeadContours.printedFilledOval(gray, width, note.head(), gap)
                        && FilledHeadContours.printedFilledOval(annotationGray, width, note.head(), gap))
                    ownedLedgers = BassLedgerEvidence.pairedTwoLedgerBassSpace(gray, annotationGray, width, height,
                            note.head(), frame[0] - 4 * gap, gap);
            }
            if (ownedLedgers == null && owner != null && owner.count == 2 && owner.index == 0
                    && note.event().staffStep() == 12 && note.event().beamCount() > 0
                    && RasterEvidence.sameRaster(gray, annotationGray) && gray != annotationGray) {
                float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, owner, note.head());
                ownedLedgers = UpperLedgerChains.pairedOccupiedUpperLedgerRows(gray, annotationGray, width, height, note.head(),
                        frame[0] - 4 * frame[1], frame[1]);
            }
            anchors.add(
                    new NoteArticulationDetector.Anchor(
                            note.head().centerX(),
                            note.head().centerY(),
                            note.staffGap(),
                            staffs.indexOf(owner),
                            owner == null ? null : owner.pitchTrack,
                            owner == null ? Float.NaN : owner.top,
                            owner == null ? Float.NaN : owner.bottom,
                            owner == null ? -1 : owner.index,
                            owner == null ? 0 : owner.count,
                            ownedLedgers));
        }
        int[] marks =
                NoteArticulationDetector.detect(labels, gray, width, height, anchors, annotationGray);
        for (int i = 0; i < withRests.size(); i++) {
            var note = withRests.get(i);
            int marksAtHead = note.articulations() | marks[i];
            if (curvedEntranceOwners.contains(joined.get(i).head()))
                marksAtHead |= NoteOrnament.SLIDE;
            if (shaftEndStaccatoOwners.contains(joined.get(i).head()))
                marksAtHead |= NoteArticulation.STACCATO;
            if (printedPortatoOwners.contains(joined.get(i).head())
                    && (marksAtHead & NoteArticulation.TENUTO) != 0)
                marksAtHead |= NoteArticulation.STACCATO;
            withRests.set(i, note.withArticulations(marksAtHead));
        }
        GraceNoteOwnership.markGraceHeads(labels, gray, width, height, joined, withRests, annotationGray);
        DotRestOwnership.markPaleBassChordGraces(joined, withRests, paleBassRoots, gray, annotationGray, width, height);
        GraceNoteOwnership.markClosedGraceTriples(labels, gray, annotationGray, width, height, joined, withRests);
        GraceNoteOwnership.markIsolatedDownstemGraces(gray, annotationGray, width, height, joined, withRests);
        GraceNoteOwnership.retainPrintedGraceSlashes(gray, annotationGray, width, height, joined, withRests);
        GraceNoteOwnership.retainCompactGraceLedgerPitches(gray, annotationGray, width, height, staffs, joined, withRests);
        GraceNoteOwnership.restoreHollowLedgerThirds(gray, annotationGray, width, height, joined, withRests);
        GraceNoteOwnership.restoreDividedChordHeads(gray, annotationGray, width, height, joined, withRests);
        GraceNoteOwnership.retainPrintedGraceWrittenTypes(gray, annotationGray, width, height, joined, withRests);
        beamHeads = new ArrayList<>();
        var locallyBeamed = new java.util.BitSet(joined.size());
        for (int i = 0; i < joined.size(); i++) {
            var note = joined.get(i);
            beamHeads.add(new CrossStaffBeamDetector.Head(
                    note.head().centerX(), note.head().centerY(), note.staffGap()));
            if (closedDottedLedgerHeads.contains(note.head())) locallyBeamed.set(i);
        }
        withRests = CrossStaffBeamDetector.mark(withRests, beamHeads, gray, width, height, locallyBeamed);
        boolean[] printedAccidental = new boolean[joined.size()];
        for (int i = 0; i < joined.size(); i++)
            printedAccidental[i] = printedAccidentalHeads.contains(joined.get(i).head());
        var finalNotes =
                TieContinuationAnalysis.withoutPitchChangedTies(
                        OpeningMeasureLayout.mark(withRests, rests, measures, labels, gray, annotationGray, width, height),
                        keyChanges,
                        printedAccidental);
        tiedNotes =
                BoundaryTieAnalysis.markBoundaryTieEvidence(
                        tieLabels, tieGray, width, height, joined, finalNotes, measures.size());
        voicedNotes = new ArrayList<>();
        for (int i = 0; i < tiedNotes.size(); i++) {
            DetectedNote printed = joined.get(i);
            int printedDirection =
                    PrintedStemDirection.detect(
                            gray,
                            width,
                            height,
                            printed.head().centerX(),
                            printed.head().centerY(),
                            printed.staffGap());
            if (paleOpeningGraceHeads.contains(printed.head()) || recoveredSlashedHeads.contains(printed.head()))
                printedDirection = 1;
            if (printedDirection == 0)
                printedDirection = FilledHeadContours.recoveredStemDirection(labels, gray, annotationGray, width, height,
                        staffs, joined, tiedNotes, i);
            if (printedValueAdmissions.getOrDefault(printed.head(), List.of())
                    .contains("SHARED_SHAFT_AND_TWO_DIAMONDS_PROVE_QUARTER"))
                printedDirection = tiedNotes.get(i).stemDirection();
            if (printedValueAdmissions.getOrDefault(printed.head(), List.of())
                    .contains("OWNED_DISPLACED_BASS_HALF_CHORD_STEM"))
                printedDirection = tiedNotes.get(i).stemDirection();
            if (printedValueAdmissions.getOrDefault(printed.head(), List.of())
                    .contains("OWNED_INTERRUPTED_HIGH_BASS_TRIPLE")) printedDirection = -1;
            if (printedValueAdmissions.getOrDefault(printed.head(), List.of())
                    .contains("FRAGMENTED_HOLLOW_BODY_WITH_ATTACHED_DOWNSHAFT")) printedDirection = -1;
            if (openingBassFlagHeads.containsKey(printed.head()) || knownDownstems.contains(printed.head()))
                printedDirection = -1;
            if (i > 0 && printedDirection != 1 && (tiedNotes.get(i).articulations() & NoteOrnament.GRACE) != 0
                    && (tiedNotes.get(i - 1).articulations() & NoteOrnament.GRACE) != 0
                    && GraceNoteOwnership.sameGraceVoice(joined.get(i - 1), printed)
                    && LedgerSpaceOwnership.steepCueRail(labels, gray, annotationGray, width, height,
                            joined.get(i - 1).head(), printed.head(), printed.staffGap())) printedDirection = 1;
            if (splitTripleGraceHeads.contains(printed.head())) printedDirection = 1;
            var compactChord = compactChords.get(printed.head());
            if (compactChord != null) printedDirection = compactChord.stemDirection();
            if (compactBassHalfSeconds.contains(printed.head())) {
                var event = tiedNotes.get(i);
                var bar = measures.get(event.measureIndex());
                float x = ScoreGeometry.clamp((printed.head().centerX() / width - bar.left()) / (bar.right() - bar.left()));
                voicedNotes.add(event.withPositionInMeasure(x).withStemDirection(-1));
                continue;
            }
            voicedNotes.add(FilledHeadContours.resolveWrittenStem(tiedNotes.get(i), printedDirection, sharedTailBeams.get(printed.head())));
        }
        NoteArticulationDetector.recoverShaftMarks(voicedNotes, anchors, gray, annotationGray, width, height);
        SlashedDyadRecovery.restoreSlashedDyads(joined, voicedNotes, labels, gray, width, height);
        for (var repaired : LedgerSpaceOwnership.restoreOpposedHollowValues(joined, voicedNotes, gray, annotationGray, width, height)) {
            var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(repaired, List.of()));
            facts.add("OPPOSED_HOLLOW_HALF");
            printedValueAdmissions.put(repaired, List.copyOf(facts));
            printedValueRoutes.computeIfPresent(repaired, (head, route) ->
                    route.withCallerState(ScoreNoteEvent.DURATION_HALF, 0, facts));
        }
        LedgerLineEvidence.restoreUpperQuarterTies(joined, voicedNotes, keyChanges, tieLabels, gray, annotationGray, width, height);
        BassDyadRecovery.recoverDisplacedLowerVoiceDots(joined, voicedNotes, gray, annotationGray, width, height);
    }

    private void recoverBassVoices() {
        EnsembleRestRecovery.recoverEnsembleSubdivision(joined, voicedNotes, annotationGray, width, height);
        BassDyadRecovery.recoverDottedUpperBeamHook(joined, voicedNotes, gray, annotationGray,
                width, height, printedValueAdmissions, printedValueRoutes);
        BassDyadRecovery.recoverCounterVoiceEighthChords(joined, voicedNotes, gray, annotationGray,
                width, height, printedValueAdmissions, printedValueRoutes);
        for (var repaired : BassDyadRecovery.recoverBeamBoundBassDyadEighths(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_BASS_DYAD_EIGHTH_BEAM", 1);
        }
        for (var repaired : BassDyadRecovery.recoverClosingBassDyadEighths(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_CLOSING_BASS_DYAD_RAIL", 1);
        }
        for (var repaired : BassDyadRecovery.recoverOpeningBassOctaveFlags(
                joined, voicedNotes, labels, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_OPENING_BASS_OCTAVE_FLAG", 1);
        }
        for (var repaired : BassDyadRecovery.recoverTerminalFlaggedBassTriads(
                joined, voicedNotes, labels, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_TERMINAL_BASS_CHORD_FLAG", 1);
        }
        for (var repaired : BassDyadRecovery.recoverInclinedBassChordEighths(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_INCLINED_BASS_CHORD_EIGHTHS", 1);
        }
        for (var repaired : TerminalBeamRecovery.recoverConvergingTerminalUpstemBeams(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_CONVERGING_TERMINAL_DOUBLE_RAIL", 2);
        }
        for (var repaired : TerminalBeamRecovery.recoverNarrowedSeamTerminalQuartets(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_CLOSED_NARROW_SEAM_QUARTET", 2);
        }
        for (var repaired : TerminalBeamRecovery.recoverInterruptedTerminalDoubleBeams(
                joined, voicedNotes, staffs, labels, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_INTERRUPTED_TERMINAL_DOUBLE_BEAM", 2);
        }
        ChordAccidentalEvidence.alignTallShafts(joined,voicedNotes,gray,annotationGray,width,height);
        var inclinedRests = new ArrayList<ScoreRestEvent>();
        for (var entry : FlaggedDyadRails.restoreInclinedDyadBeams(joined, voicedNotes, labels, gray, annotationGray, width, height,
                measures, rests, inclinedRests, printedValueAdmissions, printedValueRoutes).entrySet()) {
            var repaired = entry.getKey();
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    entry.getValue() == 2 ? "OWNED_INCLINED_DYAD_DOUBLE_BEAM" : "OWNED_DYAD_EIGHTH", entry.getValue());
        }
        if (!inclinedRests.isEmpty()) {
            rests = new ArrayList<>(rests);
            rests.addAll(inclinedRests);
            rests.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                    .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        }
        for (var repaired : BassDyadRecovery.recoverInclinedTripleBeamHeads(
                joined, voicedNotes, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_INCLINED_DOWNSTEM_TRIPLE_BEAM", 3);
        }
        for (var repaired : RemoteLedgerEvidence.recoverDenseFourRailValues(
                joined, voicedNotes, staffs, labels, gray, annotationGray, width, height)) {
            recordBeamRepair(printedValueAdmissions, printedValueRoutes, repaired,
                    "OWNED_DENSE_DOWNSTEM_FOUR_RAILS", 4);
        }
        // Opposed-pair ownership needs the printed directions of the original heads.
        // Preserve the early legacy pass and finish this proof before appending extra voices.
        for (var repaired : DotRestOwnership.completePaleBassChordQuarters(joined, voicedNotes, paleBassRoots,
                gray, annotationGray, width, height)) {
            var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(repaired, List.of()));
            facts.add("PALE_BASS_CHORD_SHARED_QUARTER");
            printedValueAdmissions.put(repaired, List.copyOf(facts));
            printedValueRoutes.computeIfPresent(repaired,
                    (head, route) -> route.withCallerState(ScoreNoteEvent.DURATION_QUARTER, 0, facts));
        }
        for (var repaired : DotRestOwnership.restoreOpeningTrebleChordQuarters(joined, voicedNotes, gray, annotationGray, width, height)) {
            var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(repaired, List.of()));
            facts.add("OWNED_STAGGERED_OPENING_QUARTER_SHAFT");
            printedValueAdmissions.put(repaired, List.copyOf(facts));
            printedValueRoutes.computeIfPresent(repaired,
                    (head, route) -> route.withCallerState(ScoreNoteEvent.DURATION_QUARTER, 0, facts));
        }
        DotRestOwnership.restoreCompactLeaps(joined, voicedNotes, labels, gray, annotationGray, width, height,
                printedValueAdmissions, printedValueRoutes);
        for (var repaired : DotRestOwnership.restoreClosingTrebleDyadRhythm(
                joined, voicedNotes, labels, gray, annotationGray, width, height)) {
            var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(repaired.head(), List.of()));
            facts.add(repaired.event().beamCount() == 0
                    ? "OWNED_BARE_CLOSING_DYAD_SHAFT" : "OWNED_CLOSING_DYAD_BACKWARD_HOOK");
            printedValueAdmissions.put(repaired.head(), List.copyOf(facts));
            printedValueRoutes.computeIfPresent(repaired.head(),
                    (head, route) -> route.withCallerState(
                            repaired.event().unbeamedDurationBeats(), repaired.event().beamCount(), facts));
        }
        for (int i = 0; i < joined.size(); i++) {
            var head = joined.get(i).head();
            var note = voicedNotes.get(i);
            boolean singleNatural = note.staffIndex() == 0 && note.staffCount() == 2 && note.beamCount() == 2
                    && DotRestOwnership.naturalOnSingleRail(joined, voicedNotes, i, labels, gray, annotationGray, width, height);
            boolean cancelled = note.staffCount() >= 3 && note.beamCount() == 2
                    && DotRestOwnership.returningNatural(joined, voicedNotes, i, gray, annotationGray, width, height);
            boolean singleSharp = note.staffIndex() == 0 && note.staffCount() == 2 && note.beamCount() == 2
                    && DotRestOwnership.terminalSharpOnSingleRail(joined, voicedNotes, i, labels, gray, annotationGray, width, height);
            if ((!cancelled && !singleNatural && !singleSharp && !closedTrebleDyads.contains(head))
                    || !cancelled && (note.staffIndex() != 0 || note.staffCount() != 2)
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.tupletDivisor() != 1 || note.crossStaffBeam()
                    || note.augmentationDots() != 0 || (note.articulations() & NoteOrnament.GRACE) != 0
                    || note.beamCount() == 1 && note.unbeamedDurationBeats() == 0) continue;
            voicedNotes.set(i, note.withBeamAndStem(1, -1, 0));
            var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(head, List.of()));
            facts.add(singleSharp ? "OWNED_SINGLE_RAIL_BESIDE_SHARP"
                    : singleNatural || cancelled ? "OWNED_SINGLE_RAIL_BESIDE_NATURAL" : "OWNED_CLOSED_TREBLE_DYAD_RAIL");
            printedValueAdmissions.put(head, List.copyOf(facts));
            printedValueRoutes.computeIfPresent(head, (component, route) -> route.withCallerState(0, 1, facts));
        }
        voicedNotes =
                CrossStaffBeamDetector.markOpposed(voicedNotes, beamHeads, gray, width, height);
        CrossStaffBeamDetector.restoreCrossedBassDyads(voicedNotes, beamHeads, gray, annotationGray, width, height);
        var alignedBassTails = CrossStaffBeamDetector.restoreAlignedBassTriples(
                voicedNotes, beamHeads, gray, annotationGray, width, height);
        recoveredBassTails = new ArrayList<RecoveredBassTail>(alignedBassTails.size());
        for (var tail : alignedBassTails) {
            var owners = new ArrayList<Component>(6);
            for (int i : tail.indices()) owners.add(joined.get(i).head());
            recoveredBassTails.add(new RecoveredBassTail(tail, owners));
        }
        CrossStaffBeamDetector.restoreCrossedUpperDottedDyads(voicedNotes, beamHeads, gray, annotationGray, width, height);
        for (var group : printedCrossedDyads) {
            int[] owners = new int[group.notes().size()];
            Arrays.fill(owners, -1);
            for (int i = 0; i < joined.size(); i++) {
                int at = group.notes().indexOf(joined.get(i).head());
                if (at >= 0) owners[at] = i;
            }
            if (owners[0] < 0) continue;
            int measure = voicedNotes.get(owners[0]).measureIndex();
            boolean sameMeasure = true;
            for (int i : owners) {
                if (i < 0 || voicedNotes.get(i).measureIndex() != measure) {
                    sameMeasure = false;
                    break;
                }
            }
            if (!sameMeasure) continue;
            for (int at = 0; at < owners.length; at++) {
                int i = owners[at];
                var note = voicedNotes.get(i);
                int direction = at == 2 || at == 3 ? -1 : 1;
                voicedNotes.set(i, note.withBeamDotsAndStem(1, 0, direction, 0).withTupletRatio(3, 2)
                        .withLeadingRest(0).withFollowingRest(0).withCrossStaffBeam());
            }
            CrossedChordRecovery.recoverCrossedOctaveNatural(owners[0], owners[1], joined, voicedNotes,
                    labels, gray, annotationGray, width, height);
            CrossedChordRecovery.recoverCrossedOctaveNatural(owners[4], owners[5], joined, voicedNotes,
                    labels, gray, annotationGray, width, height);
            CrossedChordRecovery.recoverCrossedTripletOpeningQuarter(group, joined, voicedNotes, gray, annotationGray, width, height);
            CrossedChordRecovery.restoreCrossedTripletOpeningBassOctave(joined, voicedNotes, measure, group.notes().get(0).centerX(),
                    gray, annotationGray, width, height);
        }
        CrossedChordRecovery.restoreLateLedgerOctavePitches(joined, voicedNotes, gray, annotationGray, width, height);
        // A staff's opening rest does not delay an already moving voice that crosses into it.
        for (int i = 1; i < voicedNotes.size(); i++) {
            ScoreNoteEvent incoming = voicedNotes.get(i);
            ScoreNoteEvent previous = voicedNotes.get(i - 1);
            if (!incoming.crossStaffBeam() || !previous.crossStaffBeam()
                    || incoming.leadingRestBeats() <= 0
                    || incoming.measureIndex() != previous.measureIndex()
                    || incoming.staffIndex() == previous.staffIndex()
                    || incoming.stemDirection() == 0
                    || incoming.stemDirection() != previous.stemDirection()
                    || incoming.positionInMeasure() <= previous.positionInMeasure()) continue;
            boolean restBeforeBridge = rests.stream().anyMatch(rest ->
                    rest.measureIndex() == incoming.measureIndex()
                            && rest.staffIndex() == incoming.staffIndex()
                            && rest.staffCount() == incoming.staffCount()
                            && rest.positionInMeasure() < previous.positionInMeasure()
                            && Math.abs(rest.durationBeats() - incoming.leadingRestBeats()) < .001);
            if (!restBeforeBridge) continue;
            var a = beamHeads.get(i - 1);
            var b = beamHeads.get(i);
            if (CrossStaffBeamDetector.connected(gray, width, height, a.x(), a.y(),
                    b.x(), b.y(), (a.gap() + b.gap()) / 2))
                voicedNotes.set(i, incoming.withLeadingRest(0));
        }
        clockFinalHeads = new ArrayList<Component>();
        for (var printed : joined) clockFinalHeads.add(printed.head());
        voiceSource = annotationGray != null && gray != null
                && annotationGray.length == gray.length ? annotationGray : gray;
    }

    private void resolveTiedVoices() {
        // Append extra voices after the original heads, retaining all original source indices.
        for (int i = 0; i < tiedNotes.size(); i++) {
            var n = voicedNotes.get(i);
            var printed = joined.get(i);
            if (sharedFlaggedLedgers.contains(printed.head())
                    || SharedVoiceStems.sharedDottedFlagAndDoubleBeam(n, printed, labels, gray, voiceSource,
                    width, height, staffs)) {
                if (sharedFlaggedLedgers.contains(printed.head()))
                    n = n.withArticulations(NoteOrnament.withTremolo(n.articulations(), 0));
                voicedNotes.set(i, n.withBeamDotsAndStem(2, 0, 1, 0));
                voicedNotes.add(n.withBeamDotsAndStem(1, 1, -1, 0));
                clockFinalHeads.add(printed.head());
                var facts = new ArrayList<>(printedValueAdmissions.getOrDefault(printed.head(), List.of()));
                facts.add("SHARED_DOTTED_FLAG_AND_DOUBLE_BEAM");
                printedValueAdmissions.put(printed.head(), List.copyOf(facts));
                printedValueRoutes.computeIfPresent(printed.head(), (head, route) -> route.withCallerState(0, 2, facts));
                continue;
            }
            boolean markedSharedHead = n.articulations() != 0
                    && (n.articulations() & ~NoteArticulation.ARTICULATIONS) == 0
                    && n.beamCount() == 2;
            if (gray == null
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.augmentationDots() != 0
                    || n.tupletDivisor() > 1
                    || n.tiedFromPrevious()
                    || n.boundaryTies() != 0
                    || n.articulations() != 0 && !markedSharedHead
                    || n.crossStaffBeam()) continue;
            if (n.beamCount() < 1) {
                if (SharedVoiceStems.sharedChordQuarter(voicedNotes, joined, i, gray, voiceSource, width, height)) {
                    voicedNotes.set(i, n.withStemDirection(1));
                    voicedNotes.add(n.withStemDirection(-1));
                    clockFinalHeads.add(printed.head());
                }
                continue;
            }
            if (SharedVoiceStems.sharedOpeningFlagAndDoubleBeam(n, printed, joined, gray, voiceSource, width, height)) {
                voicedNotes.set(i, n.withBeamDotsAndStem(2, 0, -1, 0));
                voicedNotes.add(n.withBeamDotsAndStem(0, 0, 1, .5f));
                clockFinalHeads.add(printed.head());
                continue;
            }
            var h = printed.head();
            float gap = printed.staffGap();
            int[] up = directionalVoiceShaft(gray, width, height, h, gap, -1);
            int[] down = directionalVoiceShaft(gray, width, height, h, gap, 1);
            int[] rawUp = voiceSource == gray ? up
                    : directionalVoiceShaft(voiceSource, width, height, h, gap, -1);
            int[] rawDown = voiceSource == gray ? down
                    : directionalVoiceShaft(voiceSource, width, height, h, gap, 1);
            // Thin counterstems can fade through a staff rule or ledger. Retry only
            // missing shaft pairs, with the same endpoints required in both rasters.
            if (voiceSource != gray && n.beamCount() >= 2
                    && (up == null || down == null || rawUp == null || rawDown == null)) {
                var upper = SingleShaftChords.faintVoiceShaft(gray, voiceSource, width, height, h, gap, -1);
                var lower = SingleShaftChords.faintVoiceShaft(gray, voiceSource, width, height, h, gap, 1);
                if (upper != null && lower != null) {
                    up = upper[0];
                    rawUp = upper[1];
                    down = lower[0];
                    rawDown = lower[1];
                }
            }
            if (up == null || down == null || up[0] - down[0] < gap * .7f) continue;
            Staff frame = staffForHead(labels, gray, width, height, staffs, h);
            if (frame == null) continue;
            int upBeams = detectBeamCount(labels, gray, width, height, h, frame, false, false, up);
            int downBeams =
                    detectBeamCount(labels, gray, width, height, h, frame, false, false, down);
            boolean missingInclinedShaft = upBeams == 0 && downBeams == 0 && n.beamCount() == 1
                    && voiceSource != gray;
            if (!missingInclinedShaft && upBeams != n.beamCount() && downBeams != n.beamCount()) continue;
            // A single rail on each side can come from overlapping adjacent beamed notes.
            // Require independent pairs of rails when neither shaft has a free tip.
            if (Math.min(upBeams, downBeams) == 1) continue;
            boolean rescuedInclinedUpstem = missingInclinedShaft && rawUp != null && rawDown != null
                    && sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawUp)
                    && SharedVoiceStems.sharedUpstemReachesBeam(gray, width, height, h, frame, gap, up, rawUp)
                    && detectBeamCount(labels, gray, width, height, h, frame, false, false, rawUp) == 1
                    && SharedVoiceStems.bareVoiceTipBelowRule(gray, width, height, frame, gap, down)
                    && SharedVoiceStems.narrowFadingVoiceTip(voiceSource, width, height, h, gap, rawDown);
            if (rescuedInclinedUpstem) {
                up = rawUp;
                upBeams = 1;
            } else if (missingInclinedShaft) {
                continue;
            }
            if (!SharedVoiceStems.corroboratesVoiceShaft(up, rawUp, gap) || !SharedVoiceStems.corroboratesVoiceShaft(down, rawDown, gap)
                    || voiceSource != gray
                            && (upBeams != detectBeamCount(labels, voiceSource, width, height, h, frame,
                                        false, false, rawUp)
                                || downBeams != detectBeamCount(labels, voiceSource, width, height, h, frame,
                                        false, false, rawDown))
                    || anotherHeadOwnsVoiceShaft(joined, printed, gap, up, upBeams > 0)
                    || anotherHeadOwnsVoiceShaft(joined, printed, gap, down, downBeams > 0)) continue;
            if (upBeams == 0 && (!bareVoiceTip(gray, width, height, h, gap, up)
                            || voiceSource != gray && !bareVoiceTip(voiceSource, width, height, h, gap, rawUp)))
                continue;
            if (downBeams == 0 && (!bareVoiceTip(gray, width, height, h, gap, down)
                            || voiceSource != gray && !bareVoiceTip(voiceSource, width, height, h, gap, rawDown))
                    && !rescuedInclinedUpstem
                    && !(upBeams == 1 && voiceSource != gray
                            && sharedBeamTouchesHead(gray, width, height, h, frame, gap, up)
                            && sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawUp)
                            && SharedVoiceStems.narrowFadingVoiceTip(gray, width, height, h, gap, down)
                            && SharedVoiceStems.narrowFadingVoiceTip(voiceSource, width, height, h, gap, rawDown))) continue;
            if ((upBeams == 0) != (downBeams == 0)) {
                int[] beamed = upBeams > 0 ? up : down;
                int[] rawBeamed = upBeams > 0 ? rawUp : rawDown;
                // The lower head's upstem crosses the upper note without
                // touching it. Keep only the upper note's own bare downstem.
                var lower = crossingMeterHeads.get(h);
                if (lower != null && upBeams > 0 && downBeams == 0
                        && joined.stream().anyMatch(peer -> peer.head().equals(lower))
                        && !sharedBeamTouchesHead(gray, width, height, h, frame, gap, up)
                        && !sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawUp)) {
                    voicedNotes.set(i, n.withBeamDotsAndStem(0, 0, -1, 1));
                    continue;
                }
                // A rule can connect a filled head to the shaft of a neighboring chord.
                // Only exclude that borrowed beam when neither raster shows head contact.
                if (!rescuedInclinedUpstem && !sharedBeamTouchesHead(gray, width, height, h, frame, gap, beamed)
                        && (voiceSource == gray
                                || !sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawBeamed))
                        && anotherHeadOwnsVoiceShaft(joined, printed, gap, beamed, false)) continue;
            }
            if (markedSharedHead) {
                // An independently printed note deeper along either shaft already owns that voice.
                if (n.stemDirection() != 0
                        && (anotherHeadOwnsVoiceShaft(joined, printed, gap, up, false)
                                || anotherHeadOwnsVoiceShaft(joined, printed, gap, down, false))) continue;
                if (upBeams != 2 || downBeams != 2
                        || !sharedBeamTouchesHead(gray, width, height, h, frame, gap, up)
                        || !sharedBeamTouchesHead(gray, width, height, h, frame, gap, down)
                        || !sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawUp)
                        || !sharedBeamTouchesHead(voiceSource, width, height, h, frame, gap, rawDown))
                    continue;
                int above = NoteArticulationDetector.detachedMarksBeyondShaft(
                        gray, voiceSource, width, height, h.centerX(), gap, up[1], -1);
                int below = NoteArticulationDetector.detachedMarksBeyondShaft(
                        gray, voiceSource, width, height, h.centerX(), gap, down[1], 1);
                if ((n.articulations() & ~above) != 0) continue;
                voicedNotes.set(i, n.withStemDirection(1));
                voicedNotes.add(n.withStemDirection(-1).withArticulations(below));
                clockFinalHeads.add(h);
                continue;
            }
            if (upBeams == 2 && downBeams == 2 && n.stemDirection() < 0) {
                int peer = GraceNoteOwnership.adjacentGraceVoiceIndex(joined, i, 1);
                if (peer >= 0 && voicedNotes.get(peer).writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && PrintedSingleBeamPath.sharpShaft(labels, width, height, up[0], up[1], gap,
                                joined.get(peer).head().centerX(), joined.get(peer).head().centerY())) continue;
            }

            boolean firstUp = upBeams == n.beamCount()
                    && (downBeams != n.beamCount() || n.stemDirection() <= 0);
            int otherBeams = firstUp ? downBeams : upBeams;
            // Shaft coordinates grow downward. ScoreNoteEvent represents up as +1.
            int printedStem = firstUp ? 1 : -1;
            voicedNotes.set(i, n.withStemDirection(printedStem));
            voicedNotes.add(
                    new ScoreNoteEvent(
                                    n.measureIndex(),
                                    n.positionInMeasure(),
                                    n.staffStep(),
                                    n.staffIndex(),
                                    n.staffCount(),
                                    n.pageY(),
                                    false,
                                    0,
                                    otherBeams,
                                    n.writtenAccidental(),
                                    otherBeams == 0 ? 1 : 0,
                                    1,
                                    0,
                                    0,
                                    n.clefBottomDiatonic(),
                                    false,
                                    0,
                                    n.compactOpening(),
                                    n.octaveShift(),
                                    0,
                                    1,
                                    -printedStem,
                                    n.kind())
                            .withVisualSize(n.visualSize())
                            .withHarmonicSemitones(n.harmonicSemitones())
                            .withOpenStringTouch(n.openStringTouch()));
            clockFinalHeads.add(printed.head());
        }
    }

    private void finishRestsAndVoices() {
        SingleShaftChords.restoreBassCounterstems(joined,voicedNotes,clockFinalHeads,labels,gray,voiceSource,width,height);
        List<PairedTremoloInk.Pair> retainedPhysicalPairs = new ArrayList<>();
        retainedPairs = BeamHeadRecovery.retainedTremoloPairs(pairedProbe, pairedComponents, joined, width, height,
                retainedPhysicalPairs);
        BeamHeadRecovery.retainStemlessOpeningHalfHeads(voicedNotes, joined, rests,
                annotationGray == null ? gray : annotationGray, width, height);
        FloatingTremoloPairs.retainFloatingTremolos(labels, annotationGray == null ? gray : annotationGray, gray,
                width, height, voicedNotes, clockFinalHeads, joined, retainedPairs);
        clockBarRoles =
                new java.util.IdentityHashMap<Object, ObservedFiniteRasterRoles.ComponentProof>();
        var ambiguousClockBarRoles =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<Object, Boolean>());
        for (var physicalPair : retainedPhysicalPairs)
            for (int id : physicalPair.railHeadIds()) {
                var component = pairedComponents.get(id);
                var head = pairedProbeHeads.get(id);
                for (var mark : physicalPair.marks()) {
                    var proof = mark.proveWholeFiniteComponent(gray, width, height, head);
                    if (proof == null) continue;
                    if (clockBarRoles.putIfAbsent(component, proof) != null)
                        ambiguousClockBarRoles.add(component);
                }
            }
        for (var ambiguous : ambiguousClockBarRoles) clockBarRoles.remove(ambiguous);

        voicedNotes = BassVoiceRecovery.restoreBareBassQuarterValues(voicedNotes, measures, gray, annotationGray, width, height);
        voicedNotes = BassVoiceRecovery.restoreSharedBassHalfValue(voicedNotes, measures, gray, annotationGray, width, height);
        var visibleHeads = new IdentityHashMap<Component, ScoreNoteEvent>();
        for (int i = 0; i < clockFinalHeads.size(); i++)
            visibleHeads.putIfAbsent(clockFinalHeads.get(i), voicedNotes.get(i));
        accidentalCarries = new ArrayList<OctaveAccidentalCarry>();
        for (var original : joined) {
            var target = visibleHeads.get(original.head());
            var origin = visibleHeads.get(accidentalCarryOwners.get(original.head()));
            if (origin != null && target != null)
                accidentalCarries.add(new OctaveAccidentalCarry(origin, target));
        }
        recoveredNaturalGlyphs = new IdentityHashMap<>(beamedThirdNaturals);
        sourceProvedNaturals.forEach(recoveredNaturalGlyphs::putIfAbsent);
        if (retainedPairs.isEmpty()) {
            voicedNotes = AccidentalRailEvidence.resolveRailHeads(voicedNotes, clockFinalHeads, measures, rests, restStaffs,
                    gray, annotationGray, width, height, diagonalTips);
        }
        voicedNotes = ShortSixteenthMeasure.trimOvercountedUpperQuartets(
                voicedNotes, rests, measures, gray, annotationGray, width, height);
        voicedNotes = WrittenPlacementResolution.retainSupportedOpticalGrace(voicedNotes);
        rests = PrintedReleaseRecovery.recoverParallelTerminalQuarterRests(rests, voicedNotes, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = SixteenthRestDetector.recoverOpposedClosingQuarter(rests, voicedNotes, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = PrintedReleaseRecovery.restoreRepeatedQuarterRestKinds(rests, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        rests = BassVoiceRecovery.restoreRepeatedDottedBassRests(rests, voicedNotes, measures, restStaffs, symbolComponents,
                labels, gray, annotationGray, width, height);
        if (!recoveredBassTails.isEmpty() && retainedPairs.isEmpty()) {
            voicedNotes = new ArrayList<>(voicedNotes);
            rests = new ArrayList<>(rests);
            BassVoiceRecovery.restoreClosedBassTailClock(voicedNotes, clockFinalHeads, rests, measures, restStaffs,
                    recoveredBassTails, symbolComponents, labels, gray, annotationGray, width, height);
        }
        rests = SixteenthRestDetector.recoverParallelLowerHalfRests(rests, voicedNotes, measures, restStaffs,
                gray, annotationGray, width, height);
        if (retainedPairs.isEmpty()) {
            var recovered = BassVoiceRecovery.restoreRaisedBeamedBassVoice(voicedNotes, clockFinalHeads, rests, measures,
                    restStaffs, labels, gray, annotationGray, width, height);
            if (!recovered.isEmpty()) {
                rests = new ArrayList<>(rests);
                rests.addAll(recovered);
            }
        }
        voicedNotes = BassVoiceRecovery.restoreOpposedBassQuarterChords(voicedNotes, clockFinalHeads, rawHeadComponents,
                rests, measures, gray, annotationGray, width, height);
        rests = BeamBandEvidence.restoreUpstemDoubleBeamRests(voicedNotes, clockFinalHeads, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height, printedValueAdmissions, printedValueRoutes);
        rests = BeamBandEvidence.restoreDownstemDoubleBeamRests(voicedNotes, clockFinalHeads, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height, printedValueAdmissions, printedValueRoutes);
        voicedNotes = BassVoiceRecovery.restoreLeadingOpposedBassFlag(voicedNotes, clockFinalHeads, rests,
                labels, gray, annotationGray, width, height);
        voicedNotes = LedgerPitchCorrection.finishOpeningLedgerOctave(voicedNotes, clockFinalHeads, openingLedgerOctave);
        rests = LedgerPitchCorrection.restoreDottedRestBeforeSixteenth(voicedNotes, clockFinalHeads, rests, gray, annotationGray, width, height);
        rests = LedgerLineEvidence.restoreRaisedEighthRests(voicedNotes, clockFinalHeads, rests, gray, annotationGray, width, height);
        voicedNotes = TieContinuationAnalysis.clearTiesAcrossSharedRests(voicedNotes, rests);
        voicedNotes = TieContinuationAnalysis.clearGraceSourceTies(voicedNotes, clockFinalHeads, tieSources);
        if (!hookedHeads.isEmpty()) {
            voicedNotes = new ArrayList<>(voicedNotes);
            rests = new ArrayList<>(rests);
            BassLedgerEvidence.restoreHookedSubdivision(voicedNotes, clockFinalHeads, rests, hookedHeads,
                    gray, annotationGray, width, height);
        }
        var ensembleLead = EnsembleRestRecovery.recoverEnsembleOpeningRest(
                voicedNotes, rests, measures, restStaffs, annotationGray, width, height);
        if (ensembleLead != null) {
            voicedNotes = ensembleLead.notes();
            rests = ensembleLead.rests();
        }
        voicedNotes = EnsembleRestRecovery.attachEnsembleInteriorRest(voicedNotes, rests);
        var repairedRests = EnsembleRestRecovery.repairEnsembleShortRests(
                voicedNotes, rests, measures, restStaffs, annotationGray, width, height);
        if (repairedRests != null) {
            voicedNotes = repairedRests.notes();
            rests = repairedRests.rests();
        }
        var lead = EnsembleRestRecovery.recoverDoubleHookLead(voicedNotes, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        if (lead != null) {
            voicedNotes = lead.notes();
            rests = lead.rests();
        }
        var octaveLead = EnsembleRestRecovery.recoverOctaveHookRests(voicedNotes, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        if (octaveLead != null) {
            voicedNotes = octaveLead.notes();
            rests = octaveLead.rests();
        }
        var adjustedVoices = PairedPulseEvidence.closeStaffVoices(voicedNotes, clockFinalHeads, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        adjustedVoices = PrintedReleaseRecovery.applyReleases(adjustedVoices, releases);
        adjustedVoices = PrintedReleaseRecovery.pairedEighthPulses(adjustedVoices, measures, restStaffs, gray, annotationGray, width, height);
        adjustedVoices = PairedPulseEvidence.pairedTriplePulses(adjustedVoices, measures, releases, restStaffs, labels, gray, annotationGray, width, height);
        voicedNotes = adjustedVoices.notes();
        rests = adjustedVoices.rests();

        var subdivisions = RawBeamedTwoBulbRests.interiorSixteenths(
                voicedNotes, rests, measures, restStaffs, gray, annotationGray, width, height);
        if (subdivisions != null) {
            voicedNotes = subdivisions.notes();
            rests = subdivisions.rests();
        }
        voicedNotes = SustainedLedgerTie.restore(voicedNotes, rests, measures, restStaffs, keyChanges,
                gray, annotationGray, width, height);
    }

    private Analysis captureAnalysis() {
        var capturedAnalysis =
                new Analysis(
                        voicedNotes,
                        keyChanges,
                        rests,
                        ScoreTremoloSource.capture(0, voicedNotes.size(), retainedPairs),
                        ScoreClockProducerSource.capture(
                                        memberCollector,
                                        pairedRoster,
                                        clockFinalHeads,
                                        voicedNotes.size(),
                                        new ExactComponentMembers.Budget(
                                                64_000_000, 128L * 1024 * 1024),
                                        clockBarRoles,
                                        printedValueRoutes,
                                        printedValueAdmissions,
                                        voicedNotes,
                                        printedEndpointPremises)
                                .withLocalAccidentals(
                                        SourceLocalAccidental.capture(
                                                symbolMembers,
                                                clefKeyMembers,
                                                originalAccidentalGlyphs,
                                                physicalSourceHeads,
                                                memberCollector,
                                                writtenAccidentalChoices,
                                                clockFinalHeads,
                                                voicedNotes,
                                                accidentalFragments,
                                                DoubleSharpEvidence.verifiedNaturalUnions(
                                                        labels,
                                                        gray,
                                                        width,
                                                        height,
                                                        rawNaturalGaps,
                                                        writtenAccidentalChoices),
                                                splitAccidentalProofs,
                                                DoubleSharpEvidence.verifiedPrintedDoubleSharps(
                                                        labels,
                                                        gray,
                                                        annotationGray,
                                                        width,
                                                        height,
                                                        measures,
                                                        staffs,
                                                        localAccidentals,
                                                        clockFinalHeads,
                                                        voicedNotes,
                                                        writtenAccidentalChoices,
                                                        staffBoundCrosses),
                                                recoveredNaturalGlyphs, ownedDyadAccidentals),
                                        accidentalCarries));
        var page =
                new ScorePageInterpretation(
                        measures,
                        voicedNotes,
                        0,
                        keyChanges,
                        List.of(),
                        List.of(),
                        rests,
                        List.of(),
                        List.of());
        var context =
                ScoreClockContextCapture.capture(
                        labels, gray, width, height, page, capturedAnalysis, null, null);
        return new Analysis(
                capturedAnalysis.notes(),
                capturedAnalysis.keyChanges(),
                capturedAnalysis.rests(),
                capturedAnalysis.tremoloSource(),
                capturedAnalysis.clockProducerSource(),
                context);
    }

    record CrossHeadIdentity(int x, int y, int staffIndex, int staffCount) {}

    record OpeningBassFlagHead(float attackX, int step) {}
}
