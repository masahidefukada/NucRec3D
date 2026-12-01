# NucRec3D v2.6.3 on Windows

## Requirements and installation

Use 64-bit Fiji with Bio-Formats, StarDist, CSBDeep and TensorFlow. These dependencies are installed separately, for both the NucRec3D macro and plugin.

1. Install Fiji from https://fiji.sc/ in a writable local folder.
2. Choose **Help > Update... > Manage update sites**. Enable all three sites: **CSBDeep**, **StarDist** and **TensorFlow**. If a site is missing, click **Update URLs** to refresh the list. Click **Close**, then **Apply changes**, wait for installation to finish, and restart Fiji.
3. Check TensorFlow through **Edit > Options > TensorFlow...**. For a standard Windows installation, use a **CPU** backend; a GPU, CUDA and cuDNN are not required. If no working library is available, select a compatible CPU library offered by this dialog, wait for the download/installation confirmation, and restart Fiji. Keep an already working CPU backend rather than switching versions unnecessarily.
4. Before running NucRec3D, open one 2D nuclear-fluorescence image (or duplicate one plane of the supplied stack). Run **Plugins > StarDist > StarDist 2D**, select **Versatile (fluorescent nuclei)**, and confirm that a label image is produced without a TensorFlow error. Internet access may be needed for the first model/library downloads.
5. Extract the complete NucRec3D ZIP to a short local path, such as `C:\NR3D263`. Do not run from inside the ZIP or from a deeply nested NAS/OneDrive folder.

**Windows uses the Fiji/Java TensorFlow backend. Installing Python TensorFlow with pip or conda does not configure it.** The macOS distribution uses a separate Python StarDist Bridge; follow `MacPython/README.md` for that route.

Official instructions: [StarDist installation](https://imagej.net/plugins/stardist#installation) and [Fiji TensorFlow configuration](https://imagej.net/develop/tensorflow). GPU setup is optional and requires additional compatible NVIDIA libraries; it is not part of the standard CPU installation above.

## Macro

Choose **Plugins > Macros > Run...** and select `Windows/NucRec3D_ver2_6_3_Windows.ijm`. Keep the adjacent `support` folder intact.

## Graphical plugin

Copy `Plugin/NucRec3D_Fiji_Plugin-2.6.3.jar` to `Fiji.app/plugins`, move any older NucRec3D JAR outside that folder, and restart Fiji. Choose **Plugins > NucRec3D > NucRec3D - 3D Nuclear Quantification**. The macro and plugin use the same processing implementation.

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
- **StarDist or CSBDeep command unavailable:** update Fiji, enable the CSBDeep, StarDist and TensorFlow update sites, restart Fiji, and check the StarDist installation before starting NucRec3D.
- **TensorFlow or native-library error:** recheck all three update sites, restart Fiji, and inspect **Edit > Options > TensorFlow...** for a working CPU library. Retest StarDist 2D before NucRec3D. If it still fails, save the complete Fiji error/log and the TensorFlow dialog details. NucRec3D does not install Fiji or TensorFlow automatically.
- **Missing or incorrect scale:** correct XYZ voxel sizes before analysis; pixel units are insufficient for physical measurements.
- **Out of memory:** restart Fiji with enough memory for the full stack and close unrelated images. Do not silently crop or resample a benchmark image to match an expected score.
- **Incomplete run:** keep the whole output folder and send the log, screenshot and input filename. Include OS, Fiji/ImageJ version, macro or plugin, selected options and elapsed time. Do not report an incomplete run as a finished analysis.
