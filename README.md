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
The standalone distribution uses one platform-independent wheel, including on Windows. Run these commands in a folder where you can save files.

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

### Score Reader at `a8c6a671`

The universal Python wheel exported MusicXML for **72 of 72 images** and matched **3,618 of 4,119 reference notes**. It scored 88.32% pitch F1 and 92.39% rhythm F1. Median time through export was 21.94 seconds on the Windows CPU test host.

Each engine received the same 24 original scores in three forms — clean, faded and simulated phone photo. The set covers solo, piano and trio layouts in Bravura and Leipzig. Each condition contains 24 images.

| Engine | Scorable exports | Exact-note F1 | Clean | Faded | Photo | Perfect images |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| HOMR 1.0.0 | 72/72 | 98.98% | 99.09% | 99.60% | 98.25% | 61/72 |
| **Score Reader 0.3.0** | **72/72** | **87.71%** | **91.63%** | **96.18%** | **75.34%** | **43/72** |
| Audiveris 5.11.0 | 67/72 | 64.76% | 87.96% | 37.32% | 62.99% | 6/72 |

Exact matches require the correct staff, measure, onset, pitch and duration. The first pass used no supplied clef, meter or key. Five faded images produced no Audiveris export and counted as missed notes. These results describe this generated set. The largest drop for Score Reader came from simulated photos.

[Scoring method and benchmark runner](benchmarks/corpus/README.md)

### Follow-up on unseen scores

On 24 new generated scores (72 images), the optimized reader matched **3,947 of 4,143 reference notes** on its first pass. Both builds exported all 72 images. Neither received a clef, meter or key hint.

| Reader build | Exact-note F1 | Pitch F1 | Rhythm F1 | Perfect images |
| --- | ---: | ---: | ---: | ---: |
| Previous build (`2f8ec00c`) | 94.36% | 95.15% | 95.23% | 44/72 |
| Optimized build (decoder SHA-256 `13dc71da6f06`) | 95.15% | 95.81% | 95.81% | 52/72 |

This set used the same generator and three image conditions with a fresh seed (`202701010212`). The other engines were tested only on the earlier set. A misread time signature and a split trio accounted for 115 of the 196 missed matches.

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

