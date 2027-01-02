# Python and Java API

[Guide](README.md) · [Python](#python) · [PDF pages](#read-a-pdf) · [Batch processing](#read-several-documents) · [Saved JSON](#export-saved-json) · [Java](#java) · [JSON output](#json-output) · [Annotations](#supply-your-own-annotations)

[Install Score Reader](../README.md#install-the-command-line-tool) first. The image
example uses [scale.png](../examples/scale.png) from the repository root.
If you installed with pip alone, replace `examples/scale.png` with your image path.

## Python

Import `score_reader` from the `score-reader` package. Existing
`sheet_music_recognition` and `sheet_interpreter` imports still work.

Use `Interpreter.interpret()` to read one image. Pass a Pillow image and reuse one interpreter per worker.

```python
from PIL import Image
from score_reader import Interpreter, write_musicxml

reader = Interpreter()
with Image.open("examples/scale.png") as image:
    page = reader.interpret(image, meter=(4, 4))

write_musicxml({"pages": [page]}, "score.musicxml")
```

### Page layout and review

`Interpreter(page_layout="auto")` looks for two pages separated by a gutter
or a page turned sideways or upside down after applying EXIF orientation.
A spread produces one continuous score in left-to-right order. Notes on both
sides still refer to the same input image. For separate scores, read each side
in its own call using `page_layout="left"` and `page_layout="right"`.

| Python `page_layout` or CLI `--page-layout` | Reading |
|---|---|
| `auto` | Use the detected layout when the reader can verify it. |
| `single` | Skip automatic splitting and quarter turns. Ordinary camera correction still applies. |
| `spread`, `left`, `right` | Use the detected pages or divide the image at its midpoint. |
| `rotate-left`, `rotate-right`, `rotate-180` | Turn the whole image by the specified amount. Left and right are quarter turns. |

The option applies to all selected pages. Layout changes require a usable read
and can fall back to the original, including for tablature. A successful change
adds `pageLayout` to the page JSON. Its `regions` give normalized input bounds
and counterclockwise quarter turns. `division` gives the fraction of analysis
height occupied by the first page. `analysisMeasureBoxes` remain in upright
reading order. Event pixels use the returned page width and height.

When the spacing of attacks disagrees with the decoded rhythm, the page may
include `timingReviewMeasures` with zero-based measure indices. The warning
counts from one. Independent voices and ornamentation can also cause these
differences. Flags alone never change a note.

For an uncertain opening piano score read at an alternate width of at least
1024 pixels, the reader can compare a 2048-pixel read. It keeps the alternate
only when the musical evidence supports a change and adds `recognitionReview`
with the analysis dimensions. Supplying an initial meter (even 4/4) or
`Interpreter(retry_uncertain=False)` disables this retry. The CLI equivalent
is `--no-retry`.

### Read a PDF

Install the `pdf` extra and use the same interpreter to recognize an entire
document. The method also accepts an image file path.

```python
from score_reader import Interpreter, write_musicxml

reader = Interpreter()
score = reader.interpret_document(
    "score.pdf",
    pages=[1, 3],
    progress=lambda done, total, page: print(f"Read page {page} ({done}/{total})"),
)
write_musicxml(score, "score.musicxml")
```

Omit `pages` to read the whole document. Page numbers are one-based, unique,
and increasing. The result keeps the physical page numbers, inherits key and
meter from previously read pages, and resolves ties across adjacent read pages.
Set the initial `meter`, quarter-note `bpm`, and `key_fifths` as needed. The
progress callback runs after each selected page, before final document assembly.
Reuse one interpreter per worker.

### Read several documents

Use `reuse_decoder()` to keep the Java worker open between reads on the same
interpreter. The first read starts the worker. With the bundled LiteRT model,
an identical grayscale page of up to 12 million pixels can reuse the previous
segmentation. The cache keeps up to eight larger pages losslessly compressed
and one small page uncompressed. It uses up to 24 MB for cached pixel data.
Built-in OCR can reuse the words it detected on an identical page
of up to 500,000 pixels. Each read applies its own supplied annotations and
decoding options. Leaving the block closes the worker and clears the saved
page data.

```python
from score_reader import Interpreter

reader = Interpreter()
with reader.reuse_decoder():
    violin = reader.interpret_document("violin.pdf")
    piano = reader.interpret_document("piano.png")
```

### Export saved JSON

Export again without running recognition:

```python
import json

from score_reader import write_mp3
from score_reader.midi import write_midi

with open("score.json", encoding="utf-8") as source:
    score = json.load(source)

bpm = score.get("initialBpm", 120)
write_midi(score, "preview.mid", bpm=bpm)
write_mp3(score, "preview.mp3", bpm=bpm)
```

MP3 uses a simple synthesized tone and the same timing as MIDI. Install the `audio` extra or provide FFmpeg with `libmp3lame`. Use `ffmpeg=` and `bitrate=` in Python, or `--ffmpeg` and `--mp3-bitrate` on the CLI.

## Java

Run `python scripts/build_java.py` to rebuild the Java core and stage the
default model. Add `src/sheet_music_recognition/score-reader-core.jar` to your
classpath. If upgrading from an older build, replace the old JAR entry.
The Java package names are unchanged. See the [model file guide](../models/MODEL_CARD.md)
if your application loads weights by path.

Supply a row-major segmentation label map and grayscale image, each as a flat `byte[]` of length `width * height`:

```java
import io.github.luckolite.interpreter.ScorePageInterpretation;
import io.github.luckolite.interpreter.SheetInterpreter;

ScorePageInterpretation page = SheetInterpreter.analyze(labels, gray, width, height);
```

Java decodes the supplied pixels; the Python reader also runs the model and OCR. Java callers can supply `SheetInterpreter.Annotations` for OCR results. See the [model card](../models/MODEL_CARD.md) for label IDs and the [decoder reference](runtime/decoder-reference.md) for runtime limits and advanced APIs.

## JSON output

The CLI and `interpret_document()` return the same document shape. Use the
[v1 JSON Schema](schema/score-v1.json) to validate the envelope and overlay
fields. Additional decoder fields may appear within v1. See the
[browser review example](../examples/review/README.md) for a coordinate overlay.

| Page field | Use |
| --- | --- |
| `sourcePage` | One-based source page number in CLI output. |
| `width`, `height`, `modelSha256` | Source overlay raster dimensions and the model used. |
| `score` | Written notes, rests, measure boxes, key, meter and tempo changes, and any retained directions. |
| `events` | MIDI pitch, start and duration in quarter-note beats, staff, pixel position, tie flags, and `sourceNoteIndex` (zero-based on the page). |
| `measureBeats`, `totalBeats`, `warnings` | Measure and page lengths in quarter-note beats, plus diagnostics. |
| `printedGrandStaff` | Optional pair of physical staves joined by a printed brace and opening connector throughout the page. |

Measure indices and event times are local to each page. Measure boxes use normalized 0–1 coordinates. Detected `bpm` is always in quarter notes per minute; `beatUnit` records the printed pulse length. For example, eighth note = 160 gives `bpm: 80` and `beatUnit: 0.5`.

When four paper edges prove strong perspective, the decoder can read the page
in a corrected analysis view. Event pixel positions and `score.measures` still
overlay the source raster. The optional `cameraPerspective` object records
`analysisWidth`, `analysisHeight`, `analysisMeasureBoxes`, and four normalized
`sourceCorners` in top-left, top-right, bottom-right, bottom-left order. Use the
corners to map any position from the analysis view back to the source.
On those pages, written notes and rests include normalized `sourceX` and `pageY`,
while `positionInMeasure` still describes the decoded written position. Evidence
whose original coordinates belong to the corrected analysis view retains that
view's dimensions and provenance.

`clefInferred` flags a fallback clef; `durationFallback` flags an unresolved duration. These flags are not confidence scores. See [playback behavior](notation/expressive-performance.md) for how written notation becomes a preview.

### Binary page guides

For a host that consumes binary guides, pass one page’s `score` to
`sheet_music_recognition.guide_writer.encode(score, guide_version=302)`.
Select a version both the host and the [standalone writer](../src/sheet_music_recognition/guide_writer_policy.py)
support. The standalone default is 302 and the supported versions are 260–308.
The complete JSON document retains information that older guides cannot express.

Measure indices start at zero. From guide 287 onward, a nonempty page can
place a courtesy key or meter change at `len(score["measures"])`. A tempo
change always belongs to an existing measure, including when its
`positionInMeasure` is 1. The `bpm` field counts quarter notes per minute
(15–1600). The printed `beatUnit` is a positive length of up to four
quarter notes.

## Supply your own annotations

Python normally runs local OCR. Pass one object per selected page to
`interpret_document(annotations=...)` or supply a JSON array to the CLI with
`--annotations file.json`. Pass a single object to `interpret(annotations=...)`.

```json
[
  {
    "words": [{"text": "mf", "left": 0.10, "top": 0.4, "right": 0.14, "bottom": 0.43}],
    "meters": [{"measureIndex": 0, "numerator": 3, "denominator": 4}]
  }
]
```

Boxes use normalized coordinates on the full page. Other optional lists are `tabWords`, `measureNumbers`, `tempoNumbers`, and `restCounts`. Number entries use `value` in place of `text` and accept an optional `annotationLeft` for the start of the printed direction. Tempo and rest counts still need supporting printed symbols. See the [decoder reference](runtime/decoder-reference.md#ocr) for Java OCR and meter matching.
