# NucRec3D

NucRec3D provides zero-shot 3D nuclear instance segmentation in Fiji through macros and a graphical plugin. Release v2.6.3 adds a shared single-file/batch interface, editable image calibration and consistent public exports using the segmentation method and fixed settings evaluated in the study.

## Install and run
Windows requires Fiji with Bio-Formats, StarDist, CSBDeep and a working TensorFlow backend. macOS additionally requires a separately configured Python StarDist Bridge for detection. The remaining processing runs in Fiji.
For a macro, keep the platform .ijm and support folder together and use Plugins > Macros > Run. For the plugin, place Plugin/NucRec3D_-2.6.3.jar in Fiji/plugins, move the previous NucRec3D plugin JAR outside plugins, and restart Fiji. Open Plugins > NucRec3D > NucRec3D - 3D Nuclear Quantification. The same JAR selects the backend for the current OS.

Choose Single file or Batch folder. Voxel sizes are read from metadata and can be corrected before analysis; missing values must be entered. Save/close other images and save/clear ROI Manager first. Batch processes direct files only, not subfolders. Keep GT masks outside the batch input folder.
Both optional QC controls default OFF: show intermediate images to watch processing or save them for later visual checks. Neither changes segmentation or measurements. Final QC projections are standard result outputs, separate from optional intermediate snapshots.
A blank output destination creates a run folder beside the input. Names use NucRec3D_Single_yyyyMMdd_HHmm or NucRec3D_Batch_yyyyMMdd_HHmm; same-minute collisions receive _002, _003, etc. Final files are in Results, including NucRec3D_Labels.tif, NucRec3D_Nuclei.csv, NucRec3D_Calibration.json and QC/mask projection PNGs. Internal .work data retain legacy names for resumability. Existing user results are preserved.
The separate Export Existing Labels plugin menu retains optional uint32 OME-TIFF and morphology export.

## Reference data and scoring
The reference dataset contains seven full nuclear-channel stacks and eleven GT regions: E17/P0 cortex CP/IMZ/VZ, E18 CP, 3-week-old mouse vibratome CP/DG, and two N2a images. Run the full stack before cropping predictions for scoring using the dataset manifest. Retain all Z planes and annotated small/border nuclei. The E18 quick-test contains the full 16x1024x1024 stack and 141 reference nuclei; it is distinct from the small functional test crops.

## Validation status
Four fresh small-stack functional runs were completed: one macro single-image run and one plugin one-image batch run on each OS. On the same OS, masks, measurements and final PNGs matched; labels were byte-identical to the previous same-OS baseline. Windows plugin intermediate display/saving was also checked. The segmentation method and fixed settings are unchanged, and output equivalence has been verified. Windows and macOS detections are not assumed to be pixel-identical.

## Source and licenses
Plugin_Source/build.py builds the frontend/exporter and embeds the supplied platform engines. Engine_Source preserves the computational sources, and Preview_Source contains the optional display utility. Minimal validation and engine-hash audits are in Validation. Original code is MIT licensed; third-party notices remain in each platform's THIRD_PARTY directory. Author-owned example images and GT are CC BY 4.0. External datasets and comparator weights retain their original terms.
