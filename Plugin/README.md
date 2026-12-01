# NucRec3D graphical plugin

The same `NucRec3D_Fiji_Plugin-2.6.3.jar` supports Windows and macOS. Copy it to Fiji/plugins, move older NucRec3D JARs outside plugins (including earlier filenames; do not keep both copies) and restart Fiji. Start Plugins > NucRec3D > NucRec3D - 3D Nuclear Quantification. See the platform README for prerequisites and operation.

The separate NucRec3D - Export Existing Labels command exports additional morphology/uint32 OME-TIFF products from saved labels; it does not repeat detection.

## Detection dependencies must be installed first

On Windows, enable **CSBDeep**, **StarDist** and **TensorFlow** through **Help > Update... > Manage update sites**, apply changes and restart Fiji. Check **Edit > Options > TensorFlow...** and run a StarDist 2D test before NucRec3D. A CPU backend is sufficient; Python TensorFlow does not configure Fiji's Java backend. Follow the complete [Windows setup](../Windows/README.md). On macOS, use the separate [Python StarDist Bridge setup](../MacPython/README.md). Copying the NucRec3D JAR alone does not install these dependencies.
