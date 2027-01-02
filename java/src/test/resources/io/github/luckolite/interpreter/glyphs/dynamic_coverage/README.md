# Dynamics coverage fixtures

Uncalibrated Bravura coverage samples from the pre-calibration resources
in Score-Reader 625c09d4, generated from the SIL Open Font License 1.1
font. See java/src/main/resources/io/github/luckolite/interpreter/glyphs/BRAVURA-OFL.txt.

The procedural page renderers apply their own resampling and display
conversion. Keep their input fixed independently of the calibrated
recognition templates. Feeding the calibrated values into those renderers
would apply a second transfer and change the original regression cases.
