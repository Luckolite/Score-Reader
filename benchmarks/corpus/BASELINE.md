# Score Reader benchmark results

## Latest fresh-work results

### Unseen printed scores at `4238fd9d`

The first pass exported all 72 images and matched 3,767 of 3,822 reference notes. Exact-note F1 was **98.56%**, pitch F1 was 98.72% and rhythm F1 was 98.67%. Mean notation error (MusicDiff OMR-NED) was 3.55%. A perfect note score can still have differences in written notation.

The build was frozen before generating 24 original scores with seed `202701010346`. Each layout group had eight scores. Each score contributed a clean render, a faded copy and a simulated phone photo. The 1,274 underlying reference notes appear three times each. The reader received no clef, key or meter hints.

| View | Matched | Reference | Predicted | Exact-note F1 | Perfect images |
| --- | ---: | ---: | ---: | ---: | ---: |
| Clean | 1,260 | 1,274 | 1,274 | 98.90% | 19/24 |
| Faded | 1,255 | 1,274 | 1,275 | 98.47% | 20/24 |
| Simulated photo | 1,252 | 1,274 | 1,273 | 98.31% | 19/24 |
| All | 3,767 | 3,822 | 3,822 | 98.56% | 58/72 |

Of 55 missed matches, 48 involved timing, four were omitted notes and three differed in pitch. Misplaced sixteenth rests on three scores shifted 27 notes early across the affected images.

- Input manifest SHA-256 `f288d2ac859a4dcb46c43aaa780f84a0457c332c4357060a86ffb603d98332bb`
- Decoder SHA-256 `503f4ebc904662616b4bd449713623957e4f1e1cf951b29ab1490671838698aa`

### Regression replay on the same images

After fixes to short rests, repeated ledger notes, shared stems and accidental placement, all 72 images exported with 3,822 exact matches and no extra notes. Mean MusicDiff OMR-NED was 1.92%, so some written notation still differed. These images guided the fixes. Use the first pass above to assess performance on unseen scores.

- Replay decoder SHA-256 `811211ad4d7e89641711db94c8e57af284a055973aab9bab2f9a1d90833a0751`

## Historical fresh-work results

### Fresh original scores at `68415f20`

24 original rendered scores with one clean and one degraded view per work. The panel includes melody, chords, and polyphony in two engraving fonts. The views are paired within each work. This synthetic set differs from the scanned-piano benchmark below.

| Views | MusicXML exports | Exact matches | Exact-note F1 | Pitch F1 | Rhythm F1 | Median through export |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All 48 views | 48/48 | 2,178/2,264 | 95.97% | 96.63% | 96.72% | 12.0s |
| 24 clean | 24/24 | 1,090/1,132 | 96.12% | 97.00% | 96.56% | 12.1s |
| 24 degraded | 24/24 | 1,088/1,132 | 95.82% | 96.26% | 96.87% | 11.8s |

On these same 48 views, the published v0.2.5 Windows wheel scored 94.50% exact-note F1. Source 68415f20 scored 95.97%, a change of +1.47 percentage points. This paired comparison uses the same files and scoring rules.

[Full results, selection, and build receipt](fresh-git-20261229/README.md)

### Score Reader v0.2.5 scanned piano

[Score Reader v0.2.5](https://github.com/Luckolite/Score-Reader/releases/tag/v0.2.5), measured December 20, 2026, using the published native Windows wheel at source `2322994c`.

| Fresh scanned piano systems | MusicXML exports | Exact-note F1 | Pitch F1 | Rhythm F1 | Mean OMR-NED | Median read |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All 30 works | 29/30 | 59.42% | 63.92% | 68.28% | 42.21% | 18s |
| 15 first systems | 15/15 | 70.27% | 76.80% | 74.43% | 35.04% | 19s |
| 15 interior systems | 14/15 | 50.46% | 53.28% | 63.20% | 49.38% | 17s |

The first-pass evaluation selected 30 different OLiMPiC development-split works before recognition, excluding all recorded previous works and duplicate input hashes. It matched 886 of 1,507 reference notes. The failed export remains included. The median read is over successful exports on five concurrent Windows CPU workers. Training overlap and unrecorded exposure are unverified.

[Full per-work results, manifest and build receipt](fresh-v025/README.md) · [Previous regression benchmarks](#latest-regression-results)

## Latest regression results

[Score Reader v0.2.3](https://github.com/Luckolite/Score-Reader/releases/tag/v0.2.3), measured December 16, 2026. Source `1553e21013d18c722d17edc413d3d9957bba535a`.
**30/30 MusicXML exports.** The 30 pages include 12 historical piano scans, 12 phone photos, and six original fixtures. Some scans were used in development, so the results measure regression performance on these pages.

| Input | MusicXML exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| All measured pages | 30/30 | 5,527/6,309 | 87.27% | 87.87% | 88.82% | 1m 25s / 2m 02s | 1m 25s / 2m 02s |
| Historical piano, all full pages | 12/12 | 3,480/4,235 | 81.74% | 82.61% | 83.88% | 1m 34s / 2m 24s | 1m 34s / 2m 24s |
| Historical piano, light | 4/4 | 647/977 | 64.73% | 66.33% | 65.53% | 1m 33s / 2m 13s | 1m 33s / 2m 13s |
| Historical piano, medium | 4/4 | 1,134/1,388 | 81.52% | 82.82% | 83.54% | 1m 33s / 1m 54s | 1m 33s / 1m 54s |
| Historical piano, dense | 4/4 | 1,699/1,870 | 91% | 91.16% | 93.95% | 1m 41s / 4m 25s | 1m 42s / 4m 25s |
| Flat phone photos | 6/6 | 813/835 | 97.13% | 97.25% | 97.49% | 1m 42s / 2m 01s | 1m 42s / 2m 01s |
| Challenging phone photos | 6/6 | 830/835 | 99.46% | 99.46% | 99.94% | 1m 17s / 1m 27s | 1m 18s / 1m 27s |
| Tilted photos (subset) | 2/2 | 309/309 | 100% | 100% | 100% | 1m 16s / 1m 16s | 1m 16s / 1m 16s |

## v0.2.4 decoder replay, December 17

All 30 pages exported to MusicXML. The reader matched **5,647** of 6,309
reference notes across 6,337 predictions (**89.31% exact-note F1**).
That is 120 more matches than v0.2.3. Of 682 measures, 562 matched exactly.
Four photos gained extra staccato marks in the final integration replay.

This run reused captured segmentation and page data. The end-to-end
timings above cover v0.2.3. The following diagnostic panels include
retained runs from earlier decoder revisions.

The first two diagnostic groups use `work-disjoint-20261214-v1`. The last
uses `reader-reserved-20261216` with 12 first systems and 12 interior systems
from different OLiMPiC works. All three groups now contain known inputs.
Use these figures for regression checks and keep them separate from the
published piano holdout.

| Group | Exports | Exact matches | Predicted | Reference | Exact-note F1 |
|---|---:|---:|---:|---:|---:|
| Rhythm and header diagnostics | 12/12 | 622 | 739 | 742 | 84.00% |
| Additional controls | 12/12 | 497 | 557 | 556 | 89.31% |
| First and interior systems | 24/24 | 1,191 | 1,403 | 1,419 | 84.41% |

Compared with `fe821a82`, the rhythm and header group gained 60 exact
matches and mean OMR-NED fell from 29.43% to about 24.81%. The 24 first and
interior systems gained 189 exact matches, with mean OMR-NED falling
from 34.20% to 24.79% and exact measures rising from 29 to 38 of 102.

The decoder shares beat subdivisions across the two hands, preserves
held voices, and checks short openings against the following music.
It also reads paired common and cut time symbols and checks the timing
of independent voices against written durations. For excerpts without a
time signature, it checks repeated subdivisions against the slower pulse.

The decoder checks competing staff lines and counts separate rests in
gaps between chords. It now checks beam ends against their stems, aligns
paired voices across staves and keeps late attacks in their printed bar.
Compared with `7eef0969`, the six changed scores gained 21 exact matches
and required 151 fewer notation edits.

At `6e988e0`, the decoder checks faint stems against both the source and
processed image before assigning two voices to one notehead. Compared
with `8ead2d78`, two excerpts gained ten exact matches and required 25
fewer notation edits. The 12 first systems in the development set reached
552 matches from 580 predictions and 596 reference notes (93.88% F1).

The next pass replayed all 90 excerpts with the corrected shared stem
directions. It exposed one extra beam fragment that disrupted two triplet
groups. At `ad8889b7`, the decoder checks an isolated beam tip even if
another check already removed the interior fragment. Both candidate
excerpts were replayed after this correction. The four changed MusicXML exports differed
from the earlier results only in stem markings.
Their playback events were unchanged.

At `2ddba9f4`, the decoder preserves a longer note above a faster moving
voice and checks closing hooks against the barline. It also uses the
moving voice to locate repeated held chords when the stems appear
flagged but carry no connecting beam or intervening rest. Ten targeted
replays gained 16 exact matches and reduced notation edits by 52 across
three excerpts. Seven controls were byte-identical. That pass combined
these ten replays with 80 retained results from the previous pass.
All 90 exports passed MusicXML schema validation.

At `aa0b7e42`, the decoder checks both stems and both short bars of a
natural against the original and processed images. A previously recognized
natural can start a tie. Seven targeted replays gained eight exact matches
across six scores and reduced notation edits by seven. The tied-note
control was byte-identical. That pass used those seven replays
and 83 retained results. All 90 exports passed MusicXML schema validation.
The 30 pages reached 5,604 exact matches (88.60% F1) and 560 exact measures
out of 682. No new end-to-end timing was measured.

At `0c2244e9`, the reader checks the key, spacing and order of signs
before the first measure of a system. This prevents a chord from taking
an accidental from the key signature. Three pages gained eight exact
matches and required 15 fewer notation edits. Thirty controls produced
identical MusicXML. After the Android method refactor, all three changes
and one control were replayed and matched the earlier candidate exactly.
The remaining 57 cases retain prior results. All 90 exports passed schema
validation. The 30 pages reached 5,612 exact matches (88.73% F1) and
562 of 682 measures exact.

At `114833a7`, the MusicXML writer keeps isolated pedal signs separate
from continuous lines. Re-exporting the 17 cases with pedal evidence
changed eight files. Seven isolated signs retained their positions, 30
pairs kept both endpoints, and one duplicate word was removed. Notation
edits fell by three. Notes and timing were unchanged. All 90 exports,
including 73 retained files, passed MusicXML schema validation.

At `0d34768e`, adjacent noteheads sharing a pitch can start together
when the written durations fill the measure and the spacing supports
that reading. A scan of 90 exports identified 11 candidate pairs across
five excerpts. Replaying those excerpts and one additional control
recovered 14 exact notes and reduced notation edits by 88 in one excerpt.
Five exports were byte-identical. All 90 exports passed schema validation.

At `d0b8f552`, the decoder identifies two strokes joining hollow notes
and checks the timing of each stem direction against the measure.
The writer reserves one voice through both ends of a tremolo. In 21
targeted replays, one excerpt gained ten exact notes and required 80
fewer notation edits. All three pairs kept their written half notes.
The other 20 exports were byte-identical. All 90 exports, including
69 retained results, passed MusicXML schema validation.

At `03ed3c44`, the reader checks repeated groups of three against the
other staff's beat positions and both ends of each printed beam. It also
checks naturals against the local paper brightness when the original
scan is shaded. Four measures on one page gained 27 exact notes and
required 163 fewer notation edits. The 13 other replays were byte-identical.
All 90 exports, including 76 retained results, passed schema validation.

The 30 pages now have 5,639 exact matches from 6,340 predictions and
6,309 reference notes (89.16% F1), with 562 of 682 measures exact.
On the 30 pages, matching without staff assignment adds 235 matches
(5,874 total, 92.88% F1). This diagnostic isolates differences in where
the parts place a voice. The primary score is 89.16%. Only one
additional match appears across the three diagnostic groups combined.

## Changes since December 14

Both runs used the same 30 pages, 6,309 reference notes, recognition model, and scorers. Higher exact-note F1 and lower notation error (OMR-NED) are better.

| Run | Exact-note F1 | Exact matches | Missed | Extra | Mean OMR-NED | Symbol edits |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [December 14](https://github.com/Luckolite/Score-Reader/blob/cd316f7d5b9523c33a45dd4f1a4be6833a3e2bfc/benchmarks/corpus/BASELINE.md) | 84.96% | 5,395 | 914 | 996 | 26.29% | 19,135 |
| v0.2.3 | 87.27% | 5,527 | 782 | 830 | 24.88% | 18,242 |

Exact-note F1 improved on six piano scans and held steady on the other 24 pages. The largest gain came from `polish-062`, where the reader matched all 219 notes, up from 123. Only `polish-105` needed more notation edits, with one extra edit and no change in exact-note F1.

| Page | Previous F1 | v0.2.3 F1 | Change in exact matches | Change in symbol edits |
| --- | ---: | ---: | ---: | ---: |
| polish-012 | 82.35% | 82.42% | +1 | -1 |
| polish-041 | 84.87% | 87.83% | +9 | -44 |
| polish-062 | 52.90% | 100.00% | +96 | -698 |
| polish-077 | 48.15% | 55.99% | +24 | -138 |
| polish-094 | 77.35% | 77.54% | +1 | -8 |
| polish-105 | 72.32% | 72.32% | 0 | +1 |
| polish-110 | 87.12% | 87.38% | +1 | -5 |

## Note counts and precision

| Input | Reference | Predicted | Exact | Missed | Extra | Exact precision | Exact recall | Page-average exact F1 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Historical piano full pages | 4,235 | 4,280 | 3,480 | 755 | 800 | 81.31% | 82.17% | 80.35% |
| Flat phone photos | 835 | 839 | 813 | 22 | 26 | 96.90% | 97.37% | 97.40% |
| Challenging phone photos | 835 | 834 | 830 | 5 | 4 | 99.52% | 99.40% | 99.51% |
| Original multi-system piano | 355 | 355 | 355 | 0 | 0 | 100% | 100% | 100% |
| Four-page smoke fixture | 49 | 49 | 49 | 0 | 0 | 100% | 100% | 100% |
| All measured pages | 6,309 | 6,357 | 5,527 | 782 | 830 | 86.94% | 87.61% | 91.52% |

## Historical piano by page

The 12 scans are full pages with four samples in each reference note-count band.

| Page | Density | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| polish-008 | light | 277 | 324 | 55 | 222 | 269 | 18.30% | 23.63% | 19.63% | 1m 40s | 1m 41s |
| polish-012 | light | 257 | 255 | 211 | 46 | 44 | 82.42% | 82.42% | 83.98% | 2m 26s | 2m 26s |
| polish-016 | dense | 535 | 535 | 505 | 30 | 30 | 94.39% | 94.39% | 96.07% | 5m 29s | 5m 29s |
| polish-024 | medium | 373 | 380 | 351 | 22 | 29 | 93.23% | 94.29% | 93.76% | 1m 25s | 1m 25s |
| polish-025 | dense | 403 | 403 | 392 | 11 | 11 | 97.27% | 97.27% | 97.27% | 1m 54s | 1m 55s |
| polish-041 | medium | 305 | 303 | 267 | 38 | 36 | 87.83% | 88.82% | 91.12% | 2m 01s | 2m 01s |
| polish-062 | light | 219 | 219 | 219 | 0 | 0 | 100% | 100% | 100% | 1m 26s | 1m 26s |
| polish-077 | medium | 334 | 334 | 187 | 147 | 147 | 55.99% | 58.98% | 56.29% | 1m 39s | 1m 39s |
| polish-090 | dense | 410 | 406 | 398 | 12 | 8 | 97.55% | 97.55% | 99.51% | 1m 29s | 1m 29s |
| polish-094 | dense | 522 | 520 | 404 | 118 | 116 | 77.54% | 78.12% | 84.84% | 1m 22s | 1m 22s |
| polish-105 | light | 224 | 224 | 162 | 62 | 62 | 72.32% | 72.32% | 72.32% | 58s | 58s |
| polish-110 | medium | 376 | 377 | 329 | 47 | 48 | 87.38% | 87.65% | 91.37% | 1m 26s | 1m 26s |

## Paired phone photos by page

The panel pairs one flat and one challenging capture of each of six printed pages. The angled captures also appear in the tilted summary row.

| Page | Capture | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| photo-i2-flat-01 | flat | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 2m 08s | 2m 08s |
| photo-i2-angle-01 | angle | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 1m 16s | 1m 16s |
| photo-k2-flat-01 | flat | 115 | 114 | 113 | 2 | 1 | 98.69% | 98.69% | 98.69% | 1m 45s | 1m 45s |
| photo-k2-curve-shadow-01 | curve-shadow | 115 | 114 | 114 | 1 | 0 | 99.56% | 99.56% | 99.56% | 1m 24s | 1m 24s |
| photo-l2-flat-01 | flat | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | 1m 54s | 1m 54s |
| photo-l2-shadow-01 | shadow | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | 1m 30s | 1m 30s |
| photo-n2-flat-01 | flat | 153 | 153 | 149 | 4 | 4 | 97.39% | 98.04% | 97.39% | 1m 39s | 1m 39s |
| photo-n2-stand-01 | stand | 153 | 153 | 153 | 0 | 0 | 100% | 100% | 100% | 1m 19s | 1m 19s |
| photo-o2-flat-01 | flat | 160 | 164 | 148 | 12 | 16 | 91.36% | 91.36% | 91.36% | 1m 25s | 1m 25s |
| photo-o2-curve-01 | curve | 160 | 160 | 156 | 4 | 4 | 97.50% | 97.50% | 100% | 1m 01s | 1m 01s |
| photo-r2-flat-01 | flat | 148 | 149 | 144 | 4 | 5 | 96.97% | 96.97% | 98.99% | 1m 18s | 1m 18s |
| photo-r2-angle-01 | angle | 148 | 148 | 148 | 0 | 0 | 100% | 100% | 100% | 1m 15s | 1m 16s |

## Original piano and smoke fixtures

The dense chord study and three-voice counterpoint each span three systems. The smoke set exercises tilted accidentals, mixed rhythms, faint ledger lines, and two-staff chords. Both sets use original compositions with reference MusicXML and reproducible image-generation recipes.

| Suite | Exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Original multi-system piano](../complex/README.md) | 2/2 | 355/355 | 100% | 100% | 100% | 46s / 47s | 46s / 47s |
| [Four-page smoke fixture](../heldout/README.md) | 4/4 | 49/49 | 100% | 100% | 100% | 6s / 9s | 6s / 9s |

## Written notation accuracy

MusicDiff OMR-NED measures the edits needed to match the printed notation. Lower is better. The reported rate is the mean of the individual page rates and is rounded for display. All pages were scored with MusicDiff 5.2, Music21 9.9.2, and converter21 4.0.1. All 30 pages were read again and rescored for written notes. The notation scores come from a prior run with byte-identical reference and exported MusicXML files and the same scorer versions.

| Suite | Pages | Mean OMR-NED | Symbol edits | Reference symbols |
| --- | ---: | ---: | ---: | ---: |
| Historical piano | 12 | 40.85% | 15,452 | 15,958 |
| Phone photos | 12 | 17.04% | 2,601 | 7,136 |
| Original multi-system piano | 2 | 8.44% | 158 | 865 |
| Synthetic smoke | 4 | 8.69% | 31 | 143 |
| All measured pages | 30 | 24.88% | 18,242 | 24,102 |

The [notation scorer instructions](README.md) explain how to reproduce the comparison from saved MusicXML exports.

## How to read the numbers

Exact matching requires the same physical staff, measure ordinal, written onset,
pitch, and written duration. Pitch F1 omits duration. Rhythm F1 omits pitch.
The scorer counts a substitution as a missed reference note and an extra
prediction. Precision uses predicted notes as its denominator and recall uses
reference notes. The summary F1 pools notes within each suite. Page-average
exact F1 gives every page equal weight. Failed exports leave the reference
notes in the denominator and contribute zero matches.

The tables describe the written notes in these samples. Notation
marks and playback have separate evaluation methods. See the
[scoring guide](README.md#reading-the-scores).

## Timing and runtime

The measured host was a shared Windows i9-10900K CPU with 20 logical CPUs. The run used Python 3.10.5, OpenJDK 21.0.10, LiteRT 2.3.0, RapidOCR 3.9.2, and ONNX Runtime 1.23.2. Up to 5 jobs ran concurrently, with 2 inference threads and one unscored warmup per job. Each page was read once. Recognition includes image preparation, inference, OCR, and notation decoding. Through-export also includes MusicXML writing. Median and p90 summarize successful page reads. Host load varies between runs, so these timings do not establish a speed change.

Percentages and durations are rounded for display. Note counts are exact.

| Artifact | SHA-256 |
| --- | --- |
| Java decoder source | `6ea3b5a9e55bc62ffb15754625250c237db3d91fe1c9b63e46341f0ca2a8dd9e` |
| Interpreter JAR | `0bed8ae6410263b593200cb59d75757bac165fca248e3b5bc23f7fd721e8faed` |
| Recognition model | `92ab7c34c27cb704d95f0cde247b3611d1563fdf1c114b9f9817abb18a7b6a93` |
| Note scorer | `2c458097f0f4073e8387c82c55df2654f73672e3007e25f963031c10594dbdb4` |

## Reproduce the measured suites

The corpus runner validates input and reference hashes, writes MusicXML and
per-page metrics, then records environment and artifact hashes in its receipt.
Use the pinned standalone source above to reproduce the tested reader.

- [Prepare and run all 12 historical piano pages](README.md#historical-piano-full-pages).
- [Prepare the paired photo corpus](README.md#reproduce-the-corpus-and-run-it).
  To select this run's photo panel, pass one `--case ID` option for each capture
  listed in the paired table.
- [Render and run the two original piano pages](../complex/README.md#reproduce).
- [Run or rescore the four original smoke pages](../heldout/README.md#run-or-verify-the-benchmark).
