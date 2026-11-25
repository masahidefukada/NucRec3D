# Package revision 2026-11-25

The algorithm version remains **2.6.1**. This package update does not change the four numerical engine JARs per platform, fixed physical settings, model selection, or output label/CSV filenames.

- Detector measurement windows are now named `NucRec3D_Nuclei`; support-folder prompts and native-helper error logs use NucRec3D.
- The detector explicitly selects its own measurement table before closing it.
- Windows TIFF export uses the same legacy encoder, stages files in a local temporary folder, and copies them to the selected output folder with Java NIO. Nuclear voxel counts are checked against the saved measurement CSV. Detailed export errors are retained.
- The export helper was verified in three Windows TIFF round-trip checks and used for the 15 external liver/HepG2 stacks. The rebuilt plugin bundles that helper. A fresh Windows GUI run of this rebuilt JAR has not been repeated.
- The macOS package receives the display/table-selection changes; its export implementation is unchanged.

The original release tag `v2.6.1` is retained. The dated package source snapshot is tagged `v2.6.1-package-20261125`. The pre-update Windows ZIP, MacPython ZIP, plugin JAR and their original checksum file are retained in the dated previous-package archive attached to the release. Example image/GT datasets are unchanged.
