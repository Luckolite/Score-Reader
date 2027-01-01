# Decoder and runtime

[Score Reader guide](../README.md)

## Standalone reader

The universal package runs the Python recognition pipeline and the shared Java
decoder on every supported platform.

- [Inference engine selection and lifecycle](../../src/sheet_music_recognition/_inference_runtime.py)
- [Java decoder launch and archive handling](../../src/sheet_music_recognition/runtime.py)
- [Page processing budget](../../src/sheet_music_recognition/page_processing_budget.py)
- [Java decoder reference](decoder-reference.md)
- [Avoid repeated impossible staff-track searches](full-width-staff-window-work.md)
- [Exact-raster OCR result reuse](ocr-result-reuse.md)
- [Exact raster preparation helpers](raster-preparation.md)
- [Serial idle release](serial-idle-release.md)

## Host integrations

Host adapters are independently built and tested. These documents describe
integrations and experimental runtime implementations outside the universal
wheel.

- [Android native inference libraries](android-native-runtime.md)
- [Android local page OCR overlap](android-page-ocr-overlap.md)
- [Rejected Android cache inputs](cache-input-handle-review.md)
- [Optional native Java decoding service](native-decoder.md)
- [Shared page OCR pipeline (experimental)](portable-ocr.md)
- [Optional desktop ONNX segmentation](portable-segmentation.md)
- [Shared OCR boundary (migration foundation)](shared-ocr.md)
- [Native tile owner retirement](two-lane-retirement.md)
