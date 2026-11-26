function nrBatchRun(root,folder,parent,show,confirm,savePreviews) {
 var IJ=Packages.ij.IJ,S=java.lang.System,Files=java.nio.file.Files,Paths=java.nio.file.Paths;
 function text(p){return String(new java.lang.String(Files.readAllBytes(p),'UTF-8'));}
 function write(p,s){Files.write(p,new java.lang.String(String(s)).getBytes('UTF-8'));}
 function csv(s){return '"'+String(s==null?'':s).replace(/"/g,'""')+'"';}
 if(Packages.ij.WindowManager.getImageCount()>0)throw new Error('Save and close all image windows before starting a batch.');
 var dir=Paths.get(String(folder)),files=new java.io.File(String(folder)).listFiles(),inputs=[];if(files==null)throw new Error('Cannot read input folder.');
 for(var i=0;i<files.length;i++){var name=String(files[i].getName());if(files[i].isFile()&&/\.(tif|tiff|czi|nd2)$/i.test(name)&&!/^SL3D_|^NucRec3D_/i.test(name))inputs.push(String(files[i].getCanonicalPath()));}inputs.sort();if(inputs.length==0)throw new Error('No input TIFF/CZI/ND2 files found in this folder.');
 var records=[],skipped=[];
 for(var i=0;i<inputs.length;i++){
  try{var meta=nrReadInputCalibration(inputs[i]),bad=false;for(var k=0;k<3;k++)if(meta.xyz[k]=='')bad=true;if(!bad&&Math.abs(Number(meta.xyz[0])-Number(meta.xyz[1]))/Number(meta.xyz[0])>.01)bad=true;
   var record={detected_xyz:meta.xyz.slice(),xyz:meta.xyz.slice(),manual:false,unit:'um',shape_zyx:meta.shape_zyx};
   if(bad)record=nrReviewInputCalibration(inputs[i],'Continue');records.push({input:inputs[i],review:record});
  }catch(e){skipped.push({input:inputs[i],status:'SKIPPED',error:String(e)});}
 }
 if(records.length==0)throw new Error('No valid Z stacks remain. '+JSON.stringify(skipped));
 if(confirm){while(true){var lines='Images: '+records.length+'; skipped: '+skipped.length+'\nXYZ voxel sizes (μm):\n';for(var i=0;i<records.length;i++)lines+=new java.io.File(records[i].input).getName()+' | '+records[i].review.xyz.join(', ')+'\n';for(var i=0;i<skipped.length;i++)lines+='SKIPPED: '+new java.io.File(skipped[i].input).getName()+' | '+skipped[i].error+'\n';
  var d=new Packages.ij.gui.GenericDialog('NucRec3D - Batch review');d.addMessage('Review image calibration before processing. Do not open or edit images during the batch.');d.addTextAreas(lines,null,14,75);d.enableYesNoCancel('Start batch','Review voxel sizes');d.showDialog();if(d.wasCanceled())return null;if(d.wasOKed())break;for(var i=0;i<records.length;i++)records[i].review=nrReviewInputCalibration(records[i].input,'Continue');}}
 var output=String(parent).trim()==''?dir:Paths.get(String(parent));if(!Files.isDirectory(output)||!Files.isWritable(output))throw new Error('Output folder must exist and be writable.');
 var batch=nrCreateDatedRun(output,'Batch'),status=skipped.slice(),started=String(java.time.Instant.now());S.setProperty('nucrec3d.batch.result',String(batch));
 function save(){var lines='Input,Status,Seconds,Nuclei,Output,Error\n';for(var k=0;k<status.length;k++){var x=status[k];lines+=[x.input,x.status,x.seconds||'',x.nuclei||'',x.output||'',x.error||''].map(csv).join(',')+'\n';}write(batch.resolve('Batch_Status.csv'),lines);write(batch.resolve('Batch_Status.json'),JSON.stringify({started_utc:started,preview:show,save_previews:!!savePreviews,images:status},null,2)+'\n');}
 save();
 var script=text(Paths.get(String(root),'support/single_file.ijm'));
 try{for(var i=0;i<records.length;i++){
  if(IJ.escapePressed()){status.push({input:records[i].input,status:'CANCELLED',error:'Escape pressed before image'});break;}
  var rec=records[i],stem=String(new java.io.File(rec.input).getName()).replace(/[^A-Za-z0-9_.-]/g,'_').substring(0,60),work=Files.createDirectory(batch.resolve(('000'+(i+1)).slice(-3)+'_'+stem)),begin=S.nanoTime();
  S.setProperty('nucrec3d.batch.work',String(work));S.setProperty('nucrec3d.batch.preview',String(show));S.setProperty('nucrec3d.batch.preview.save',String(!!savePreviews));S.setProperty('nucrec3d.batch.preview.folder',String(batch.resolve('Previews').resolve(('000'+(i+1)).slice(-3)+'_'+stem)));
  try{var q=function(s){return '"'+String(s).replace(/\\/g,'\\\\').replace(/"/g,'\\"')+'"';};
   var one=script.replace('root=File.getParent(getInfo("macro.filepath"))+File.separator;','root='+q(String(root)+java.io.File.separator)+';').replace('input=File.openDialog("Select a single-channel nuclear image");','input='+q(rec.input)+';');
   Packages.ij.Macro.setOptions('x='+rec.review.xyz[0]+' y='+rec.review.xyz[1]+' z='+rec.review.xyz[2]);S.clearProperty('nucrec3d.macro.outputs');
   var interpreter=new Packages.ij.macro.Interpreter();interpreter.setIgnoreErrors(true);interpreter.run(one);var error=interpreter.getErrorMessage();if(error!=null)throw new Error(String(error));
   var exported=S.getProperty('nucrec3d.macro.outputs');if(exported==null)throw new Error('No verified export produced.');
   var recordPath=Paths.get(String(exported),'NucRec3D_Run.json');if(!Files.isRegularFile(recordPath))recordPath=Paths.get(String(exported),'SL3D_Run.json');var run=JSON.parse(text(recordPath));write(work.resolve('COMPLETE.txt'),'NucRec3D experimental batch image complete\n');status.push({input:rec.input,status:'COMPLETE',seconds:(S.nanoTime()-begin)/1e9,nuclei:run.nuclei_count,output:String(exported),calibration:rec.review});
  }catch(e){write(work.resolve('FAILED.txt'),String(e)+'\n');status.push({input:rec.input,status:'FAILED',seconds:(S.nanoTime()-begin)/1e9,error:String(e),output:String(work)});}
  finally{Packages.ij.Macro.setOptions(null);S.clearProperty('nucrec3d.batch.work');IJ.runMacro('setBatchMode(false);run("Close All");');save();}
 }}finally{S.clearProperty('nucrec3d.batch.work');S.clearProperty('nucrec3d.batch.preview');S.clearProperty('nucrec3d.batch.preview.folder');S.clearProperty('nucrec3d.batch.preview.save');Packages.ij.Macro.setOptions(null);}
 var counts={complete:0,failed:0,skipped:0,cancelled:0};for(var j=0;j<status.length;j++){var k=String(status[j].status).toLowerCase();if(counts[k]!=null)counts[k]++;}write(batch.resolve('BATCH_FINISHED.json'),JSON.stringify({counts:counts,preview:show,finished_utc:String(java.time.Instant.now()),batch:String(batch)},null,2)+'\n');IJ.log('NucRec3D batch finished: '+JSON.stringify(counts)+' | '+batch);return String(batch);
}
function nrBatchInteractive(root,folder,show,save){
 var d=new Packages.ij.gui.GenericDialog('NucRec3D - Batch output');d.addDirectoryField('Output parent folder (optional)','');d.addMessage('Process input files directly inside the selected folder (not subfolders).\nEach image uses its own metadata. Missing calibration is requested before processing.\nA final list lets you review or correct all voxel sizes.');d.showDialog();if(d.wasCanceled())return;
 return nrBatchRun(root,folder,String(d.getNextString()),show,true,save);
}
