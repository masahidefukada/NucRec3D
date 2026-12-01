# macOS Python StarDist Bridge setup

This folder contains the existing detection bridge used by the authors. It performs Python neural inference while Fiji performs percentile normalization, non-maximum suppression and rasterization. It is an additional dependency of the macOS macro and plugin.

1. Install a suitable Python 3 environment compatible with the TensorFlow/StarDist versions in `requirements.txt`. The authors' recorded environment is in `tested_environment.txt`; it is an environment record, not a guarantee that every version is available for every Mac architecture.
2. In Terminal, create/activate your environment and install the requirements, for example:
   `python3 -m venv "$HOME/nucrec3d-stardist"`
   `"$HOME/nucrec3d-stardist/bin/python" -m pip install -r requirements.txt`
3. Make the runtime folder `~/Library/Application Support/FijiStarDistPython` and copy `worker.py` into it.
4. Download the public model in that environment with `python -c "from stardist.models import StarDist2D; m=StarDist2D.from_pretrained('2D_versatile_fluo'); print(m.basedir / m.name)"`. The printed directory is the downloaded model location. Copy the downloaded model directory contents (including `config.json`, `thresholds.json` and `weights_best.h5`) into `~/Library/Application Support/FijiStarDistPython/model`. This downloads an existing model; it does not train one. Model files retain their upstream terms.
5. Create `~/Library/Application Support/FijiStarDistPython/bridge.properties` with one line: `python=/absolute/path/to/your/environment/bin/python`. Use your actual absolute path; do not include shell variables or quotes in the value.
6. Copy `Python_StarDist_Bridge.jar` to Fiji/plugins and restart Fiji. Keep StarDist and CSBDeep installed in Fiji: the bridge uses their Java classes.
7. Run the supplied NucRec3D example. If inference fails, inspect `~/Library/Application Support/FijiStarDistPython/worker.log` and the Fiji log.

The bridge expects a single preprocessed XY image when called by NucRec3D. It is not a standalone 3D segmentation application. Its Python/model paths are local to each user and must not be copied verbatim from another computer.

The English setup procedure has been checked against the existing implementation and runtime files. A fresh-environment installation and independent English-only user trial have not yet been completed.
