# Optional desktop ONNX segmentation

The optional `NativeSegmentation` adapter runs the desktop conversion of the
original Music Sheets v3 model. It returns one class byte per grayscale pixel
and verifies the model checksum before creating its session. It uses
`max(2, min(4, availableProcessors))` intra-operation threads, matching the
existing managed-processing cap. Other session options, pixel packing, tiling,
edge ownership, class validation and exact-white prediction reuse are unchanged.
The separate Python reader retains its existing v4 model and execution policy.

This adapter is outside the default JDK-only Java core. No ONNX runtime binary,
converted model, private score, phone data or new mandatory dependency is added.
Supply the official `com.microsoft.onnxruntime:onnxruntime:1.25.1` desktop JAR and
an already verified local conversion to build and run the generated controls:

```sh
python scripts/build_java.py
python scripts/build_portable_segmentation.py --onnx-jar /path/to/onnxruntime-1.25.1.jar \
  --model /path/to/verified-v3-segmentation.onnx --java /path/to/java
```

Omit `--model` to compile only. Both supplied artifacts are checksum-checked.
The separate runtime option supports a Java installation with a compatible
Windows C++ runtime; it does not modify the build JDK or download anything.
The parity test compares every label byte with an independently compiled copy
of the previous two-thread adapter on six original generated rasters, repeated
calls and unchanged caller arrays. Shapes include padded, tile-boundary,
overlapping and narrow pages; patterns include white, shaded, ruled and random
pixels. This is output compatibility evidence, not a recognition-accuracy claim.

## Artifact lineage

| Artifact | SHA-256 |
| --- | --- |
| Original Apache-2.0 v3 TFLite | `9504caccc669ee1cf2fcdf5963f77d26102f44714b2bca28dfe7d4a62eed0af8` |
| Existing v3 ONNX conversion | `e436efe12ddc598add9540378d6772622a2ad9d7bdb1f9d4c0ab87e3144402a7` |
| Official ONNX Runtime 1.25.1 desktop JAR | `749793ebed63743fec853d093da7987a86ea5cd592d54fba898cd3233100c381` |

The ONNX artifact was converted from that exact TFLite with tf2onnx 1.16.1,
opset 16. It stores the same weights and retains float32 grayscale inputs and
int64 class outputs. This change does not reconvert, train, quantize or replace
any artifact. The original weights remain part of the project's own synthetic
training lineage; see the [model card](../../models/MODEL_CARD.md) and
[lineage](../../models/lineage.json).

A local desktop paired test on one 5.8-megapixel page completed segmentation in
33.4 rather than 48.8 seconds, with exact complete labels in four paired runs.
The median elapsed time fell 31.5%; process CPU time rose 34.0%. This measured
packing, inference and merging with identical model/runtime artifacts. It excludes
OCR, later interpretation, network transfer and phone processing. Results depend
on CPU, page and concurrency. Increasing threads does not establish universally
identical internal floating-point operations; complete labels and downstream
page output are checked separately before desktop release. A private comparison
of 22 complete pages produced identical pixel-label hashes and every serialized
page field; the source images and decoded private data are not distributed.

## Exact 2× CPU upsampling

The CPU adapter verifies the original model hash and applies a small checked
recipe to the three 2× nearest-neighbor resize operators. Half-pixel and
asymmetric coordinates both select floor(output / 2) with nearest-floor
sampling at this scale. The recipe changes the coordinate attributes while
preserving weights, inputs, outputs, and tile ownership.

The generate_onnx_cpu_nearest_recipe.py script reproduces the stock and
cropped CPU recipes with ONNX 1.19.1. The loader checks the source and
derived graph hashes.

In two Windows worker page pairs, segmentation took 0.83–0.87 seconds less
with four inference threads and produced identical complete label masks and
score guides. The paired LiteRT experiment at two threads measured changes
under 0.3% on both Android model variants.
