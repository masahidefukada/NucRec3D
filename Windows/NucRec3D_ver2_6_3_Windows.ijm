// NucRec3D Mac unified single-file / batch interface, e04.
root=File.getParent(getInfo("macro.filepath"))+File.separator;
Dialog.create("NucRec3D 2.6.3 - Windows");
Dialog.addChoice("Mode",newArray("Single file","Batch folder"),"Single file");
Dialog.addCheckbox("Show intermediate previews (optional)",false);
Dialog.addCheckbox("Save QC preview images (optional)",false);
Dialog.addMessage("Optional QC aids: show intermediate images to watch processing, or save them\nfor later visual quality checks. Displaying or saving these previews does not\nchange segmentation results or measurements. Both options default to OFF.\nVoxel sizes are read from metadata; missing values will be requested.\nAll voxel sizes can be reviewed and corrected before analysis.");
Dialog.show();
mode=Dialog.getChoice();nrShow=Dialog.getCheckbox();nrSave=Dialog.getCheckbox();
nrShowText="false";if(nrShow)nrShowText="true";
nrSaveText="false";if(nrSave)nrSaveText="true";
if(mode=="Single file"){
 input=File.openDialog("Select a single-channel nuclear image");
 eval("script",File.openAsString(root+"support/single.js")+"nrSingleInteractive("+q(root)+","+q(input)+","+nrShowText+","+nrSaveText+");");
}else{
 folder=getDirectory("Choose a folder of nuclear Z stacks");
 eval("script",File.openAsString(root+"support/run_folder.js")+File.openAsString(root+"support/calibration.js")+File.openAsString(root+"support/batch.js")+"nrBatchInteractive("+q(root)+","+q(folder)+","+nrShowText+","+nrSaveText+");");
}
function q(s){s=replace(s,"\\","\\\\");s=replace(s,"'","\\'");s=replace(s,"\n","\\n");s=replace(s,"\r","\\r");return "'"+s+"'";}
