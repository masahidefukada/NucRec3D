# NucRec3D

NucRec3D performs zero-shot 3D nuclear instance segmentation in Fiji. It reconstructs candidate nuclei in 3D and reconciles them with instances linked across slices. It exports integer nuclear masks, counts, calibrated volumes and centroids.

## Install and run

**Windows.** Use Fiji with Bio-Formats, StarDist and CSBDeep installed and a working TensorFlow backend for StarDist. Verify that Fiji can run StarDist 2D with the *Versatile (fluorescent nuclei)* model. Download the Windows macro ZIP or the graphical plugin JAR from [Releases](../../releases).

**macOS.** Use the MacPython macro ZIP or the graphical plugin with the macOS backend. Nuclear detection requires a separately installed and configured Python StarDist Bridge and its compatible Python environment. The remaining processing runs in Fiji.

For the **macro**, extract the ZIP and keep its support folder next to the macro. In Fiji choose **Plugins → Macros → Run…** and select the platform macro. For the **graphical plugin**, copy the JAR into Fiji's plugins directory, restart Fiji and open **Plugins → NucRec3D**.

Use a calibrated single-channel nuclear Z-stack. Close other images and clear the ROI Manager before running. Select the input and a new output directory, and process all optical sections if prompted. The analysis uses fixed settings. The standard outputs include `SL3D_Labels.tif`, `SL3D_Nuclei.csv` and a calibration sidecar. The SL3D prefix is retained for compatibility.

## Example and evaluation data

Download the E18 quick-test ZIP from [Releases](../../releases). It contains a nuclear OME-TIFF and a matching integer reference mask with 141 annotated nuclei. The full reference dataset includes E17 and P0 paraffin cortex, 3-week-old mouse brain vibratome cortex and dentate gyrus, and cultured N2a cells. Its manifest provides voxel sizes and scoring ROI coordinates. Segment the full stack first, then crop the predicted labels to the scoring ROI where applicable.

## Source

The platform directories contain the Fiji macro and support scripts. `Engine_Source` contains the Java engine sources. `Plugin_Source` contains the graphical plugin source and its build script. To rebuild the graphical plugin, run `python3 Plugin_Source/build.py --fiji /path/to/Fiji`, with a Fiji-bundled JDK or a JDK bin directory passed with `--jdk`. The build packages the supplied platform engines. Third-party notices accompany the engine distributions.

## Package update 2026-11-25

The current Windows and macOS macro ZIPs and graphical plugin include the display/table-selection fixes. The Windows package also includes the verified TIFF export compatibility repair. Numerical engine version remains v2.6.1. See [package revision details](PACKAGE_REVISION_20261125.md) and [validation scope](PACKAGE_VALIDATION_20261125.json). Legacy `SL3D_` output filenames remain for compatibility.
