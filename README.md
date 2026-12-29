# Score Reader — Optical Music Recognition

Convert sheet-music images and scanned PDFs to **MusicXML, MIDI, JSON, MP3 and engraved PDF**
with offline optical music recognition (OMR). Score Reader includes downloadable
model weights, a Java decoder and a Python API and command-line tool, available
as **`score-reader`** (PyPI package and command) and **`score_reader`** (Python import).

[![Build and test](https://github.com/Luckolite/Score-Reader/actions/workflows/ci.yml/badge.svg)](https://github.com/Luckolite/Score-Reader/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](https://github.com/Luckolite/Score-Reader/blob/main/LICENSE)

[Quick start](#install--use) · [Review demo](https://github.com/Luckolite/Score-Reader/tree/main/examples/review) · [Benchmarks](#benchmarks) · [Score Reader guide](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md) · [Python / Java API](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [Downloads](https://github.com/Luckolite/Score-Reader/releases)

**Code and weights are Apache-2.0 licensed, including commercial and closed-source use.**
You don't need to publish your own code. [License and notice requirements](https://github.com/Luckolite/Score-Reader/blob/main/docs/licensing.md).

## What it supports

**Printed scores** &nbsp; → &nbsp; **MIDI · MP3 · MusicXML · JSON**

<details>
<summary>🎹 &nbsp; Piano, violin &amp; ensembles</summary>

- **Parts and staves** — Read a piano grand staff, a solo violin line or an ensemble score. Each staff can have its own barlines, even when measures start and end at different points across parts.
- **Pitch and rhythm** — Read notes, chords, rests and grace notes in the context of the clef, key signature and printed accidentals. Track changes in key, meter and tempo as the piece progresses.
- **Phrasing and dynamics** — A tie extends a note across written durations. A [slur](docs/recognition/markings/printed-slur-recognition.md) groups separately played notes into a phrase. Score Reader keeps these distinct and can also recognize dynamic markings.
- **Repeats and endings** — Recognize repeat signs and alternate endings, such as a first ending that leads back to the repeat and a second ending that continues the piece.

</details>

<details>
<summary>🎸 &nbsp; 6- &amp; 7-string guitar tabs</summary>

- **Strings and tuning** — Read six- and seven-string tabs with tuning headers, including sharps, flats and explicit octave numbers. The string tuning and fret number together determine the pitch.
- **Rhythm** — Follow written durations, dotted rests and triplets. A chord counts as one triplet position, even when you strike several strings. A rest takes one position and a grace note takes none. Score Reader estimates missing rhythms.
- **Playing techniques** — Recognize hammer-ons, pull-offs, slides, vibrato, bends and releases. In `5h7~`, the player hammers on from fret 5 to fret 7, then adds vibrato on fret 7.
- **Bends and strums** — A bend arrow marked `½` raises the pitch by one semitone. A `full` bend raises it by two. Marked downstrokes play from bass to treble and upstrokes reverse the order.

[Tab notation and timing](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/guitar-tabs.md) · [Guitar effects and examples](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/tab-gestures.md)

</details>

<details>
<summary>🎧 &nbsp; Playback &amp; export</summary>

**Listen with MIDI or synthesized MP3.** The preview follows recognized performance markings while the score keeps its written durations.

- **Tempo** — `rit.` and `rall.` slow the music gradually. `ritenuto` slows it immediately. `a tempo` restores the earlier tempo.
- **Holds and articulation** — A fermata extends a sounding note or a silent rest. Breath marks add a short pause, tremolos repeat attacks and `sfz` accents the start of a note.
- **Piano pedal** — Notes released inside a recognized sustain pedal bracket continue sounding until the pedal lifts.

| Format | What you can do |
| --- | --- |
| **MusicXML** | Edit the reconstructed concert-pitch score in a notation editor. The original page layout and guitar tab placement are omitted. |
| **JSON** | Match note events to the scan using pitch, start time, duration, staff and pixel coordinates. Inspect measure boundaries and recognition warnings. |
| **[Engraved PDF](#optional-engraved-pdf-preview)** | Print a newly typeset score with Score-Engraver. |

[Playback rules](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/expressive-performance.md) · [Export formats](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [JSON fields](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md#json-output)

</details>

## Install & Use

### 📱 Android Demo

Import a PDF or image, then generate a play-along track. Download on [Google Play](https://play.google.com/store/apps/details?id=com.musicsheets)

### Install the command-line tool

Use **Python 3.10 or 3.11** and **Java 17+** on your PATH (or set `JAVA_HOME`).
Run these commands in a folder where you can save files.

```sh
python -m pip install "score-reader[pdf,audio]"
score-reader "My score.png" -o score.json --musicxml score.musicxml
score-reader "My scan.pdf" --pages 1 -o preview.json --mp3 preview.mp3
```

Remove `--pages 1` to read the whole PDF. Compare the first measure with the
print before relying on the export. Recognition can miss notes or misread rhythms.

[Try the bundled scale](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#try-the-bundled-scale) · [Choose an export](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#choose-an-export) · [Troubleshooting](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#troubleshooting)

Processing runs locally. Run `score-reader --help` for all options.

| Option | What it sets |
| --- | --- |
| `-o score.json` or `--output score.json` | Where to write the recognition JSON |
| `--musicxml score.musicxml` | Export the recognized score as MusicXML |
| `--midi score.mid` | Export the recognized notes as MIDI |
| `--mp3 score.mp3` | Export a synthesized preview. The `audio` extra supplies the required FFmpeg |
| `--pages 1,3` | PDF pages to read |
| `--bpm 90` | Initial quarter-note tempo (default 120 BPM) |
| `--instrument violin` | Resolve printed open-string harmonics using standard violin tuning |

[API and output details](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [Standalone JAR and model downloads](https://github.com/Luckolite/Score-Reader/releases)

## Benchmarks

### Score Reader at `68415f20`

24 original rendered scores with one clean and one degraded view per work. The panel includes melody, chords, and polyphony in two engraving fonts. The views are paired within each work. This synthetic set differs from the scanned-piano benchmark below.

| Views | MusicXML exports | Exact matches | Exact-note F1 | Pitch F1 | Rhythm F1 | Median through export |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All 48 views | 48/48 | 2,178/2,264 | 95.97% | 96.63% | 96.72% | 12.0s |
| 24 clean | 24/24 | 1,090/1,132 | 96.12% | 97.00% | 96.56% | 12.1s |
| 24 degraded | 24/24 | 1,088/1,132 | 95.82% | 96.26% | 96.87% | 11.8s |

On these same 48 views, the published v0.2.5 Windows wheel scored 94.50% exact-note F1. Source 68415f20 scored 95.97%, a change of +1.47 percentage points. This paired comparison uses the same files and scoring rules.

[Full results, selection, and build receipt](benchmarks/corpus/fresh-git-20261229/README.md)

### Score Reader v0.2.5 scanned piano

[Score Reader v0.2.5](https://github.com/Luckolite/Score-Reader/releases/tag/v0.2.5), measured December 20, 2026, using the published native Windows wheel at source `2322994c`.

| Fresh scanned piano systems | MusicXML exports | Exact-note F1 | Pitch F1 | Rhythm F1 | Mean OMR-NED | Median read |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All 30 works | 29/30 | 59.42% | 63.92% | 68.28% | 42.21% | 18s |
| 15 first systems | 15/15 | 70.27% | 76.80% | 74.43% | 35.04% | 19s |
| 15 interior systems | 14/15 | 50.46% | 53.28% | 63.20% | 49.38% | 17s |

The first-pass evaluation selected 30 different OLiMPiC development-split works before recognition, excluding all recorded previous works and duplicate input hashes. It matched 886 of 1,507 reference notes. The failed export remains included. The median read is over successful exports on five concurrent Windows CPU workers. Training overlap and unrecorded exposure are unverified.

[Full per-work results, manifest and build receipt](benchmarks/corpus/fresh-v025/README.md) · [Previous regression benchmarks](benchmarks/corpus/BASELINE.md#latest-regression-results)

## Integration and model

Use `Interpreter` and `write_musicxml` from Python, or `SheetInterpreter.analyze()`
from Java. See [API examples and output format](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md).
An optional [native Java decoding service](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/native-decoder.md) supports
bounded, source-matched geometry and analysis requests from local workers.
The Python reader runs bundled-model OCR automatically on images and scanned PDFs.
When a photo shows one small page surrounded by empty space, the reader looks for
the paper edges or a group of staves on a light background. It straightens the page
and runs recognition again at the larger scale. It keeps the original image and
maps the result back to it. For best results, show all four corners of a single page.
If the crop has too few notes or measures, the reader falls back to the original.

Score Reader can also turn a sideways or upside-down page upright and read a
two-page spread from left to right. When the layout is uncertain, use
`--page-layout spread`, `left`, `right`, `rotate-left`, `rotate-right` or
`rotate-180`. Choose `single` to keep the original orientation and page count.
See [page layout and review](docs/integration.md#page-layout-and-review) for
the Python options and how to find measures that may need a rhythm check.

The separate [shared Java OCR pipeline](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/portable-ocr.md) and optional ONNX
binding remain available for cross-platform evaluation. The optional
[desktop ONNX segmentation adapter](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/portable-segmentation.md) uses the pinned
v3 conversion without changing the default Python model.

The bundled v4 model comes from our own synthetic training lineage, without pretrained
weights or commercial score scans. See the [model card](https://github.com/Luckolite/Score-Reader/blob/main/models/MODEL_CARD.md), [evaluation](https://github.com/Luckolite/Score-Reader/blob/main/models/evaluation.json),
[training guide](https://github.com/Luckolite/Score-Reader/blob/main/training/README.md) and [source origins](https://github.com/Luckolite/Score-Reader/blob/main/docs/source-provenance.md).

See the [repository layout](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#repository-layout) to find code, tests, models, and integrations.
The [contributor guide](https://github.com/Luckolite/Score-Reader/blob/main/CONTRIBUTING.md) covers source builds, tests, and bug reports.

## Optional engraved PDF Preview

Export an image, scanned PDF or existing MusicXML file through
[Score-Engraver](https://github.com/Luckolite/Score-Engraver).
The package includes Score-Engraver for offline exports, including the first
export. Java 17 or newer is required. Install Git and a JDK to fetch and compile
newer engraver releases automatically.

```sh
python -m pip install "score-reader[pdf]"
score-reader sheet.png --sheet-pdf sheet.pdf --layout single-staff
score-reader score.musicxml --sheet-pdf score.pdf --layout guitar
```

On each PDF export, Score Reader checks GitHub's latest published release,
fetches its exact Git tag when needed, and compiles it locally into the user
cache. Bravura comes from Score Reader. Only the release check and source
download use the network. Your score stays on your computer.

If the update fails, PDF export uses the cached or bundled release with a
warning. Set `SCORE_READER_OFFLINE=1` to skip the check. Other exports never
fetch the engraver.

| Layout | What it does |
| --- | --- |
| `original` (default) | Preserves the MusicXML parts, staves, and voices. Score-Engraver typesets the score. |
| `guitar` | Engraves pitched music in standard six-string guitar tab with automatic string and fret placement. |
| `single-staff` | Combines parts with matching measure numbers and matching divisions, key, meter, and transposition changes at the same score positions. Keeps separate voices. |

Layout changes apply only to the engraved PDF. The separate `[pdf]` extra
enables scanned PDF input.

