// NucRec3D v2.6.3: calibrated 3D nuclear instance segmentation.
// 1. Normalize local nuclear intensity at a fixed physical scale.
// 2. Detect nuclei on two sampling grids and link detections across Z.
// 3. Combine complementary masks and select a mask for each nucleus.
// 4. Refine image-supported free boundaries while preserving deep interiors and contacts.
// 5. Export labels, nuclear measurements, calibration, and analysis settings.
root=File.getParent(getInfo("macro.filepath"))+File.separator;
if(!File.exists(root+"support/pipeline.js"))exit("Keep this macro together with its support folder.");
input=File.openDialog("Select a single-channel nuclear image");
originalInput=input;
eval("script",File.openAsString(root+"support/calibration.js")+"nrReviewInputCalibration("+quoteJS(input)+",'Continue');");
calibrationChoice=call("java.lang.System.getProperty","nucrec3d.calibration.manual","");
manualCalibration=0;
if(calibrationChoice=="true")manualCalibration=1;
manualX=call("java.lang.System.getProperty","nucrec3d.calibration.xyz0","");
manualY=call("java.lang.System.getProperty","nucrec3d.calibration.xyz1","");
manualZ=call("java.lang.System.getProperty","nucrec3d.calibration.xyz2","");
eval("script",File.openAsString(root+"support/run_folder.js")+File.openAsString(root+"support/macro_output.js")+"nrChooseRunFolder("+quoteJS(input)+");");
work=call("java.lang.System.getProperty","nucrec3d.macro.work","");
runFolder=work;
work=runFolder+".work"+File.separator;File.makeDirectory(work);
if(!manualCalibration){
 call("java.lang.System.clearProperty","nucrec3d.input.calibration.error");
 eval("script",File.openAsString(root+"support/calibration.js")+"try{nrValidateCalibratedInput("+quoteJS(input)+");}catch(e){java.lang.System.setProperty('nucrec3d.input.calibration.error',String(e));}");
 calibrationError=call("java.lang.System.getProperty","nucrec3d.input.calibration.error","");
 if(calibrationError!=""&&calibrationError!="null")exit(calibrationError);
}
if(manualCalibration){
 workFiles=getFileList(work);
 if(workFiles.length!=0)exit("Manual calibration requires a new empty output folder.");
 call("java.lang.System.clearProperty","nucrec3d.calibrated.input");
 eval("script",File.openAsString(root+"support/calibration.js")+"nrPrepareCalibratedInput("+quoteJS(input)+","+quoteJS(work+"Calibrated_Input")+","+quoteJS(manualX)+","+quoteJS(manualY)+","+quoteJS(manualZ)+");");
 input=call("java.lang.System.getProperty","nucrec3d.calibrated.input","");
 if(input==""||input=="null")exit("Calibration preparation failed. See the Fiji Log.");
 
}
work=work+"Analysis"+File.separator;File.makeDirectory(work);
setBatchMode(true);
call("java.lang.System.clearProperty","sl3d.pipeline.result");
eval("script",File.openAsString(root+"support/pipeline.js")+"sl3dPipelineRun("+quoteJS(root)+","+quoteJS(input)+","+quoteJS(work)+",'','');");
setBatchMode(false);
result=call("java.lang.System.getProperty","sl3d.pipeline.result","");
if(result==""||result=="null")exit("NucRec3D could not finish. See the Fiji Log for the error. Completed steps can be resumed.");
reviewRecord=call("java.lang.System.getProperty","nucrec3d.calibration.review","");
if(!File.exists(work+"Voxel_Size_Review.json"))File.saveString(reviewRecord,work+"Voxel_Size_Review.json");
eval("script",File.openAsString(root+"support/run_folder.js")+File.openAsString(root+"support/macro_output.js")+"nrExportResult("+quoteJS(root)+","+quoteJS(result)+","+quoteJS(originalInput)+","+quoteJS(runFolder+"Results")+");");
print("NucRec3D complete. Results: "+runFolder+"Results");
function quoteJS(s){s=replace(s,"\\","\\\\");s=replace(s,"'","\\'");s=replace(s,"\n","\\n");s=replace(s,"\r","\\r");return "'"+s+"'";}
