# Reviewer and independent user guide

## 1. Read the paper

Read the manuscript and its single combined Supplementary Data file. The supplement includes Methods, Figures S1–S6, Tables S1–S5 and the language-model-use note. Current review copies accompany the authors' sharing folder; publication links will be recorded in the manuscript after release.

The final v31 figure mapping is: S1 expanded workflow; S2 reconciliation examples; S3 volume agreement; S4 F1 curves; S5 public liver/HepG2 examples; S6 N2a and cortical renderings. Tables S1–S5 report reconciliation, external evaluation and runtime/platform checks.

## 2. Download and install

Download the platform ZIP from the NucRec3D v2.6.3 release; use the release asset, not just GitHub's automatically generated source archive. Follow `Windows/README.md` or `MacPython/README.md`. The plugin is also available as a standalone JAR, but the Fiji/StarDist dependencies remain required. For Windows, the three required Fiji update sites are **CSBDeep**, **StarDist** and **TensorFlow**. Complete the TensorFlow/StarDist test in `Windows/README.md` before starting NucRec3D. No Japanese instructions are needed.

## 3. Run a supplied example

Unzip `NucRec3D-E18-quick-test-v1.zip`. Use the nuclear-channel OME-TIFF as the input and retain the reference/GT TIFF separately. Select Single file, confirm metadata-derived voxel sizes and run with unchanged analysis settings. The test stack has 16 optical sections of 1024 x 1024 pixels, with X=Y=0.06589411277490786 micrometres and Z=0.40391843468682176 micrometres. It is a full stack, not an instant toy test; the reported Windows run took about 10 minutes 40 seconds on the authors' PC, and your runtime can differ.

Run the same image with both the macro and plugin if testing their equivalence. Use the same OS, calibration and processing settings; their final integer labels and measurements should agree. Optional intermediate QC controls change display/saving only.

For quantitative figure reproduction, use `NucRec3D_evaluation_and_figure_source_data_20261210_v31.zip`. The image/GT collection is `NucRec3D-reference-dataset-v2.zip`; its image pixels, labels and calibration manifest are unchanged from v1, while its documentation matches manuscript v31.

## 4. Check exported results

Look for `Results/NucRec3D_Labels.tif`, `NucRec3D_Nuclei.csv`, `NucRec3D_Calibration.json` and final QC/mask projections. Inspect fluorescence and masks through the complete stack, including orthogonal views. A reference mask is for comparison, not a second input channel. Nuclear counts alone do not measure instance accuracy.

For quantitative reproduction, use the full benchmark manifest and the scoring protocol in the Supplementary Methods: calibrated voxel masks, one-to-one 3D IoU matching and F1 at the specified thresholds. Include all annotated small/border nuclei. The E18 example is illustrative and should not be conflated with the held-out cortical summary.

## 5. Return feedback

Please return the entire run folder as a ZIP, including `.work`, together with OS and Fiji/ImageJ versions, macro/plugin choice, elapsed time, selected QC options and comments on installation or usability. For errors, include the exact error message, a screenshot and the Fiji log. Indicate separately whether the run completed and whether the masks looked plausible. Do not send only a screenshot of a final count.

## 6. Reproduce the cortex-fine-tuned Cellpose comparator

The separate release asset `NucRec3D-Cellpose-cortex-fine-tuned-LN7-v1.zip` contains the evaluated weight, training manifest, version requirement and inference code/settings. Its README explains how to supply raw calibrated ZYX images. Do not substitute another fine-tuned model or normalize the input twice. The final quantitative archive contains Cellpose-SAM settings/metrics separately; no SAM weight is redistributed.
