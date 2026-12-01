# NucRec3D v2.6.3 on macOS

Install Fiji with Bio-Formats, StarDist and CSBDeep (https://fiji.sc/; https://imagej.net/plugins/stardist). NucRec3D uses the Python StarDist Bridge for detection on macOS; the remaining processing runs in Fiji. The bridge still requires the Fiji StarDist/CSBDeep Java classes for normalization and non-maximum suppression.

## Configure the detection bridge

The `Bridge` folder supplies the existing bridge JAR, Java source and Python worker without changing their processing code. See `Bridge/INSTALL.md`. A separate Python environment and the public `2D_versatile_fluo` model are required. They are not silently installed by the NucRec3D macro/plugin.

## Macro and plugin

For the macro choose **Plugins > Macros > Run...** and select `MacPython/NucRec3D_ver2_6_3_Mac.ijm`; keep `support` beside it.
For the graphical plugin copy `Plugin/NucRec3D_Fiji_Plugin-2.6.3.jar` to `Fiji.app/plugins`, remove older NucRec3D JARs from that directory, restart Fiji, and choose **Plugins > NucRec3D > NucRec3D - 3D Nuclear Quantification**. Install/configure the bridge first for either interface.

## Run an image or batch

Save and close unrelated Fiji images and save/clear ROI Manager before running.
Select **Single file** or **Batch folder**, choose the input, and check the X, Y and Z voxel sizes read from metadata. Enter missing values or correct incorrect values in micrometres. A batch contains only direct image files in the selected folder; subfolders are not processed. Keep reference masks outside the input folder.

The two optional QC controls (intermediate display and intermediate image saving) default to OFF. They do not change segmentation or measurements. Standard final QC/mask projection PNGs are exported regardless of these intermediate options.

Leave the output destination blank to create a run folder beside the input. Run folders are named `NucRec3D_Single_yyyyMMdd_HHmm` or `NucRec3D_Batch_yyyyMMdd_HHmm`; collisions receive `_002`, `_003`, etc. Final files are under `Results`, including `NucRec3D_Labels.tif`, `NucRec3D_Nuclei.csv`, `NucRec3D_Calibration.json`, and projection PNGs. Preserve the whole run folder, including `.work`, for diagnosis or reproducibility. Legacy internal filenames are retained for compatibility; public results use NucRec3D names.

## Check the results

Open the nuclear image and label stack in Fiji and compare them in XY and orthogonal views. Confirm calibration and inspect dense regions and stack boundaries for missed, merged or split nuclei. The integer label image identifies nuclear instances; the nuclear CSV contains calibrated measurements. Boundary-nucleus volumes describe the observed portion of the stack. Compare prediction masks with the supplied reference mask, not just the number of labels. Full-stack inference precedes scoring within the reference ROI.

macOS and Windows detections need not be pixel-identical. Compare macro and plugin results within the same OS using the same image/calibration/options. Do not treat an exact nuclear count as a universal installation test.

## Troubleshooting

- **Native TIFF export failed / file not found:** extract locally to a short writable path (for example `C:\NR3D263` on Windows). Do not run inside the ZIP or use a deeply nested network/OneDrive path.
- **StarDist or CSBDeep command unavailable:** update Fiji, enable the StarDist and CSBDeep update sites, restart Fiji, and check the StarDist installation before starting NucRec3D.
- **TensorFlow or native-library error:** follow the platform-specific StarDist installation guidance and record the complete Fiji error/log. NucRec3D does not install Fiji or TensorFlow automatically.
- **Missing or incorrect scale:** correct XYZ voxel sizes before analysis; pixel units are insufficient for physical measurements.
- **Out of memory:** restart Fiji with enough memory for the full stack and close unrelated images. Do not silently crop or resample a benchmark image to match an expected score.
- **Incomplete run:** keep the whole output folder and send the log, screenshot and input filename. Include OS, Fiji/ImageJ version, macro or plugin, selected options and elapsed time. Do not report an incomplete run as a finished analysis.
