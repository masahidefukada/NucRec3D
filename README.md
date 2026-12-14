# NucRec3D

NucRec3D v2.6.3 provides zero-shot 3D nuclear instance segmentation in Fiji through macros and a graphical plugin. No specimen-specific training is required. Image calibration allows fixed physical processing scales to be applied to stacks with different voxel spacings. This distribution uses the segmentation method and fixed settings evaluated in the manuscript.

## Downloads

Download the [Windows package](https://github.com/masahidefukada/NucRec3D/releases/download/v2.6.3/NucRec3D-v2.6.3-Windows.zip), [macOS package](https://github.com/masahidefukada/NucRec3D/releases/download/v2.6.3/NucRec3D-v2.6.3-MacPython.zip), or [standalone plugin JAR](https://github.com/masahidefukada/NucRec3D/releases/download/v2.6.3/NucRec3D_Fiji_Plugin-2.6.3.jar). Fiji and the detection dependencies are installed separately.

The [release page](https://github.com/masahidefukada/NucRec3D/releases/tag/v2.6.3) also provides the E18 quick-test, full reference dataset, quantitative evaluation/figure source data and checksum list. Author-owned example data are CC BY 4.0; the release includes the license text. External liver and HepG2 source images are obtained from their original repositories, not redistributed here.

## Start here

- **Windows:** [installation and complete user guide](Windows/README.md).
- **macOS:** [installation and complete user guide](MacPython/README.md), including the Python detection bridge.
- **Graphical plugin:** [plugin installation](Plugin/README.md).
- **Independent check:** [reviewer guide](REVIEWER_GUIDE.md).
- **Benchmark data:** download `NucRec3D-E18-quick-test-v1.zip` for an initial full-stack check or `NucRec3D-reference-dataset-v2.zip` for the seven-stack/eleven-reference-region collection from the release assets.

Fiji and the detection dependencies are installed separately. On Windows, enable **CSBDeep**, **StarDist** and **TensorFlow** in Fiji's update sites, restart Fiji, and verify StarDist 2D as described in [Windows/README.md](Windows/README.md). The same prerequisites apply to the macro and plugin. On macOS, follow the separate [Python StarDist Bridge setup](MacPython/README.md).

## Distribution contents

`Windows` and `MacPython` contain platform macros and support files. `Plugin` contains the shared JAR. `Plugin_Source`, `Engine_Source` and `Preview_Source` contain source code. `Validation` contains implementation/functional-check records. No model retraining is performed when running NucRec3D.

## Data and evaluation

The reference collection contains paraffin mouse cortical CP/IMZ/VZ, vibratome cortical plate/DG and cultured N2a images. Process the full nuclear-channel stack before cropping predictions to the scoring ROI specified in the manifest. Retain all acquired optical sections and annotated small/border nuclei. E18 CP is a developmental/illustrative field, not part of the primary held-out E17.5/P0 cortical benchmark. See the manuscript and Supplementary Methods for annotation roles, matching, metrics and comparator settings.

## Validation and limitations

Recorded publication reproducibility checks cover 23 image stacks on both OSs with both interfaces (92 completed runs); within each OS, 46 paired macro/plugin comparisons produced identical labels and measurements. This does not establish pixel-identical outputs between OSs, support for every acquisition format, or a clean installation test on every computer.

## Licensing and citation

Original NucRec3D code is MIT licensed; third-party notices remain in each package. Author-owned image/GT data are CC BY 4.0. Public models, external datasets and comparator weights retain their original terms. See `LICENSE`, `CITATION.cff` and dataset notices. The public StarDist model is downloaded from its upstream provider, not relicensed as NucRec3D code.

## Evaluation and figure source data

Use `NucRec3D_evaluation_and_figure_source_data_20261210_v31.zip` for the final figure/table mapping, five-method supplementary curves (including Cellpose-SAM), volume pairs, reconciliation review and runtime data. The main Fig. 1C compares four methods; Supplementary Fig. S4 and Table S2 retain the built-in Cellpose nuclei comparator. `NucRec3D-reference-dataset-v2.zip` updates documentation only; image/GT pixels and scoring coordinates are unchanged. Computational code and NucRec3D v2.6.3 settings are unchanged.

## Evaluated fine-tuned Cellpose comparator

Download [`NucRec3D-Cellpose-cortex-fine-tuned-LN7-v1.zip`](https://github.com/masahidefukada/NucRec3D/releases/download/v2.6.3/NucRec3D-Cellpose-cortex-fine-tuned-LN7-v1.zip). It contains the exact evaluated `Paraffin_LN7_v1_20261104` weight, checksum, training manifest, inference wrapper and fixed preprocessing/cleanup settings. Use Cellpose 3.1.1.2; this comparator is separate from NucRec3D and Cellpose-SAM. The archive preserves upstream Cellpose copyright and BSD-style redistribution terms. See its README and THIRD_PARTY_NOTICES.md.

Archived software and comparator: https://doi.org/10.5281/zenodo.24703792. Benchmark/reference and evaluation data: https://doi.org/10.5281/zenodo.24703899. These are reserved record DOIs; they become publicly resolvable when the Zenodo records are published.
