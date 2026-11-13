// NucRec3D v2.6.1: calibrated 3D nuclear instance segmentation.
// 1. Normalize local nuclear intensity at a fixed physical scale.
// 2. Detect nuclei on two sampling grids and link detections across Z.
// 3. Combine complementary masks and select a mask for each nucleus.
// 4. Refine image-supported free boundaries while preserving deep interiors and contacts.
// 5. Export labels, nuclear measurements, calibration, and analysis settings.
root=File.getParent(getInfo("macro.filepath"))+File.separator;
if(!File.exists(root+"support/pipeline.js"))exit("Keep this macro together with its support folder.");
input=File.openDialog("Select a single-channel nuclear image");
work=getDirectory("Select an empty output folder, or a previous NucRec3D v2.6.1 folder to resume");
Dialog.create("NucRec3D v2.6.1 — Windows");
Dialog.addMessage("Segment nuclei in a calibrated 3D image.\nInput: one nuclear channel, one timepoint, one image series.\nNuclei at image edges are retained.\nAll processing runs in Fiji; no external Python is required.\nSave and close other images before starting.");
Dialog.show();
call("java.lang.System.clearProperty","sl3d.pipeline.result");
eval("script",File.openAsString(root+"support/pipeline.js")+"sl3dPipelineRun("+quoteJS(root)+","+quoteJS(input)+","+quoteJS(work)+",'','');");
result=call("java.lang.System.getProperty","sl3d.pipeline.result","");
if(result==""||result=="null")exit("NucRec3D could not finish. See the Fiji Log for the error. Completed steps can be resumed.");
print("NucRec3D complete. Results: "+result);
function quoteJS(s){s=replace(s,"\\","\\\\");s=replace(s,"'","\\'");s=replace(s,"\n","\\n");s=replace(s,"\r","\\r");return "'"+s+"'";}
