function nrStagePreview(engineRoot,path,stage,kind){
 var S=java.lang.System;if(String(S.getProperty('nucrec3d.batch.preview','false'))!='true'&&String(S.getProperty('nucrec3d.batch.preview.save','false'))!='true')return;
 var file=new java.io.File(String(engineRoot),'support/nucrec3d-preview.jar'),key='nucrec3d.preview.loader.'+file.getCanonicalPath()+'.'+file.lastModified(),loader=S.getProperties().get(key);
 if(loader==null){var urls=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.net.URL'),1);urls[0]=file.toURI().toURL();loader=new java.net.URLClassLoader(urls,Packages.ij.IJ.getClassLoader());S.getProperties().put(key,loader);}
 var types=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Class'),4),args=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Object'),4),values=[path,stage,kind,S.getProperty('nucrec3d.batch.preview.folder')];for(var k=0;k<4;k++){types[k]=java.lang.Class.forName('java.lang.String');args[k]=new java.lang.String(String(values[k]));}loader.loadClass('org.nucrec3d.preview.v262.ProgressPreview').getMethod('showStage',types).invoke(null,args);
}
// Execute the NucRec3D v2.6.3 analysis and validate completed steps before reuse.
// All orchestration, cache validation, fusion, decision and export execute inside Fiji.
// Only the frozen detector macros invoke the installed Python StarDist Bridge.
function sl3dAnalysisRun(root,input,work,fine,coarse) {
 var IJ=Packages.ij.IJ, F=java.io.File, Files=java.nio.file.Files, S=java.lang.System;
 function fail(s){throw new Error('NucRec3D: '+s);}
 function file(p){return new F(String(p));}
 function canonical(p){return String(file(p).getCanonicalPath());}
 function text(p){return String(new java.lang.String(Files.readAllBytes(file(p).toPath()),'UTF-8'));}
 function write(p,s){Files.write(file(p).toPath(),new java.lang.String(String(s)).getBytes('UTF-8'));}
 function sha(p){var md=java.security.MessageDigest.getInstance('SHA-256'),is=new java.io.BufferedInputStream(new java.io.FileInputStream(String(p))),buf=java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE,1048576);try{var n;while((n=is.read(buf))>0)md.update(buf,0,n);}finally{is.close();}var b=md.digest(),o='';for(var k=0;k<b.length;k++)o+=('0'+(b[k]&255).toString(16)).slice(-2);return o;}
 function exists(p){return file(p).isFile();}
 function obj(p){return JSON.parse(text(p));}
 function eq(a,b){return JSON.stringify(a)===JSON.stringify(b);}
 function fingerprint(p){if(!exists(p))fail('Missing file: '+p);return {path:canonical(p),sha256:sha(p)};}
 function settings(p){var o={},lines=text(file(p).getParent()+'/SL3D_Settings.txt').split(/\r?\n/);for(var i=0;i<lines.length;i++){var at=lines[i].indexOf('=');if(at>0)o[lines[i].substring(0,at)]=lines[i].substring(at+1);}return o;}
 function num(o,k,n){if(!isFinite(Number(o[k]))||Math.abs(Number(o[k])-n)>5e-5)fail('Invalid branch setting '+k+': '+o[k]);}
 function branch(p,grid){
  if(String(file(p).getName())!=='SL3D_Labels.tif')fail('Select SL3D_Labels.tif.');
  var dir=String(file(p).getParent()),o=settings(p);
  if(!exists(dir+'/COMPLETE.txt')||exists(dir+'/FAILED.txt'))fail('Branch incomplete: '+dir);
  if(canonical(o.Input)!==input||o.Nucleus_channel!=='C1')fail('Branch raw input/channel differs from selected image.');
  if(o.XY_border_policy!=='Keep'||(o.Local_normalization!=='1'&&o.Local_normalization!=='true'))fail('Require XY edges retained and local normalization enabled.');
  num(o,'Detection_reference_XY_um',grid);num(o,'Detection_blur_sigma_um',.2);num(o,'Local_width_um',16.8688928704);num(o,'Local_gamma',.7);num(o,'Anchor_probability',.75);num(o,'Candidate_probability',.5);
  var exp=dir+'/EXPERIMENT.json';if(exists(exp)){var e=obj(exp);if(e.config){num(e.config,'nms',.3);num(e.config,'volume_um3',25);num(e.config,'max_slice_area_um2',8);if(e.config.rejoin!==true)fail('Unvalidated rejoin setting.');}}
  return {labels:fingerprint(p),settings:fingerprint(dir+'/SL3D_Settings.txt'),scale:fingerprint(dir+'/SL3D_Napari_Display.json')};
 }
 function artifact(dir,files){var a={directory:canonical(dir),files:{}};for(var i=0;i<files.length;i++)a.files[files[i]]=sha(dir+'/'+files[i]);return a;}
 function check(a){for(var k in a.files)if(!exists(a.directory+'/'+k)||sha(a.directory+'/'+k)!==a.files[k])fail('Completed stage changed: '+a.directory+'/'+k);}
 function attempt(name){var p=work+'/'+name+'_'+String(S.currentTimeMillis());if(file(p).exists())fail('Attempt folder collision. Retry.');return p;}
 root=canonical(root)+'/';input=canonical(input);work=canonical(work);
 if(/[\t\r\n]/.test(root+input+work))fail('Paths containing tabs/newlines are unsupported.');
 if(!file(work).isDirectory())fail('Select an existing work folder.');
 if(fine)fine=canonical(fine);if(coarse)coarse=canonical(coarse);
 if(Boolean(fine)!==Boolean(coarse))fail('Both detection inputs are required.');
 var bundle=obj(root+'FILE_SHA256.json'),code={};for(var k in bundle){if(k==='README_日本語.md')continue;var h=sha(root+k);if(h!==bundle[k])fail('Package modified: '+k);code[k]=h;}
 var source=fingerprint(input),statePath=work+'/pipeline.json',state;
 function save(){var tmp=statePath+'.tmp';write(tmp,JSON.stringify(state,null,2)+'\n');Files.move(file(tmp).toPath(),file(statePath).toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
 if(exists(statePath)) {state=obj(statePath);if(state.version!=='2.6.1'||!eq(state.source,source)||!eq(state.code,code))fail('Source or package differs from this work folder. Select a new empty work folder.');}
 else {var children=file(work).list();if(children.length!==0)fail('A new run requires an empty work folder.');state={version:'2.6.1',source:source,code:code,condition:'C65_T_joint_anchor',edges:'keep XY and Z',stages:{},started_utc:String(java.time.Instant.now())};save();}
 var started=S.nanoTime(),timings={};
 // Metadata-only reader validates the input without allocating the raw volume.
 var reader=new Packages.loci.formats.ImageReader();try{reader.setId(input);if(reader.getSeriesCount()!==1||reader.getSizeC()!==1||reader.getSizeT()!==1||reader.getSizeZ()<2||reader.isRGB())fail('This version requires one series, one nuclear channel, one timepoint, and a Z stack. Export the nuclear channel first.');}finally{reader.close();}
 nrStagePreview(root,input,'Original fluorescence','raw');
 var stages=state.stages,stem=String(file(input).getName());stem=stem.substring(0,stem.lastIndexOf('.'));
 function detect(key,selected,grid,norm){
  var a=stages[key];if(a){check(a.artifact);var now=branch(a.labels,grid);if(!eq(now,a.validation))fail(key+' source/settings changed.');if(selected&&canonical(selected)!==canonical(a.labels))fail(key+' import differs from saved run.');IJ.showStatus('NucRec3D: reusing completed detection');return a.labels;}
  var t=S.nanoTime(),labels=selected,mode='import_existing';
  if(!labels){mode='fresh_detection';var dir=attempt('01_'+key),args=root+'\t'+input+'\t'+dir+'/'+'\t'+(norm||'-');IJ.showStatus('NucRec3D: detecting nuclei');var result=IJ.runMacroFile(root+'support/Detector_'+key+'.ijm',args);labels=dir+'/'+stem+'/SL3D_Labels.tif';if(result!==null&&String(result).indexOf('[aborted]')===0)fail(key+' macro aborted: '+result);}
  var validation=branch(labels,grid),files=['SL3D_Labels.tif','SL3D_Settings.txt','SL3D_Napari_Display.json','COMPLETE.txt'];var d=String(file(labels).getParent());
  if(key==='D01'&&exists(d+'/SL3D_Nuclear_Detection_Input.tif'))files.push('SL3D_Nuclear_Detection_Input.tif');
  a={labels:canonical(labels),mode:mode,validation:validation,artifact:artifact(d,files),seconds:(S.nanoTime()-t)/1e9};stages[key]=a;save();return a.labels;
 }
 // Import validations happen before any new detection, so a mistaken selection fails early.
 if(fine)branch(fine,.13);if(coarse)branch(coarse,.26);
 fine=detect('D01',fine,.13,'');var norm=String(file(fine).getParent())+'/SL3D_Nuclear_Detection_Input.tif';
 if(!coarse&&!stages.L01&&!exists(norm))fail('The saved normalized image is missing. Start a new run in an empty output folder.');
 nrStagePreview(root,norm,'Normalized fluorescence','raw');nrStagePreview(root,fine,'Fine-grid masks','labels');
 coarse=detect('L01',coarse,.26,norm);
 nrStagePreview(root,coarse,'Coarse-grid masks','labels');
 var urls=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.net.URL'),4);urls[0]=file(root+'support/sl3d-object.jar').toURI().toURL();urls[1]=file(root+'support/sl3d-v2.jar').toURI().toURL();urls[2]=file(root+'support/sl3d-boundary.jar').toURI().toURL();urls[3]=file(root+'support/sl3d-v261.jar').toURI().toURL();var loader=new java.net.URLClassLoader(urls,IJ.getClassLoader());
 function callRun(name,args){var types=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Class'),4),values=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Object'),4);for(var i=0;i<4;i++){types[i]=java.lang.Class.forName('java.lang.String');values[i]=new java.lang.String(args[i]);}var previous=S.out,sink=new java.io.PrintStream(new java.io.ByteArrayOutputStream());try{S.setOut(sink);return String(loader.loadClass(name).getMethod('run',types).invoke(null,values));}finally{S.setOut(previous);sink.close();}}
 try {
  var p=stages.proposal;if(p){check(p.artifact);IJ.showStatus('NucRec3D: reusing combined masks');}else{var t=S.nanoTime(),dir=attempt('02_F140Z070');IJ.showStatus('NucRec3D: combining nuclear masks');callRun('sl3dfusion.SL3DMultiscale',[fine,coarse,dir,'1.4,1.0,false,0.7']);p={labels:dir+'/SL3D_Labels.tif',artifact:artifact(dir,['SL3D_Labels.tif','SL3D_Fusion_Review.json','SL3D_Napari_Display.json','COMPLETE.txt']),seconds:(S.nanoTime()-t)/1e9};stages.proposal=p;save();}
  var o=stages.object;if(o){check(o.artifact);IJ.showStatus('NucRec3D: reusing nuclear masks');}else{var t=S.nanoTime(),dir=attempt('03_O100T00');IJ.showStatus('NucRec3D: selecting nuclear masks');var result=callRun('sl3dfusion.SL3DObjectDecision',[fine,p.labels,dir,'1.0,0.0']);write(result+'/SL3D_Settings.txt','Macro_version=2.6.1\nAlgorithm=D01+L01/F140Z070/O100T00\nInput='+input+'\nNucleus_channel=C1\nXY_border_policy=Keep\nZ_border_policy=Keep\nDecision_shell_um=1.0\nMinimum_shell_support_um3=0.5\nDecision_tolerance=0\nProposal_radius_um=1.4\nProposal_Z_margin_um=0.7\nMax_added_fraction_of_anchor=1.0\nPython_scope=StarDist_detection_only\nPipeline_manifest='+statePath+'\n');o={result:result,artifact:artifact(result,['SL3D_Labels.tif','SL3D_Nuclei.csv','SL3D_Napari_Labels.tif','SL3D_Napari_Display.json','SL3D_Object_Review.json','SL3D_Settings.txt','COMPLETE.txt']),seconds:(S.nanoTime()-t)/1e9};stages.object=o;save();}
  var b=stages.boundary;if(b){check(b.artifact);IJ.showStatus('NucRec3D: reusing refined boundaries');}else{var t=S.nanoTime(),dir=attempt('04_Boundary');IJ.showStatus('NucRec3D: refining nuclear boundaries');var result=callRun('sl3dfusion.SL3DBoundary',[input,o.result+'/SL3D_Labels.tif',dir,'fixed']);write(result+'/SL3D_Settings.txt','Macro_version=2.6.1\nAlgorithm=D01+L01/F140Z070/O100T00/ContactRaw\nInput='+input+'\nNucleus_channel=C1\nXY_border_policy=Keep\nZ_border_policy=Keep\nBoundary_intensity_source=original_raw\nBoundary_band_um=1.0\nContact_range_um=1.5\nFree_shape_weight=0.5\nSurface_regularization_um=0.15\nBoundary_smooth_sigma_um=0.2\nFree_shape_evidence_gate=clip(2*relative_signal,0,1)\nDeep_core_keep_um=1.0\nPython_scope=StarDist_detection_only\nPipeline_manifest='+statePath+'\n');b={result:result,artifact:artifact(result,['SL3D_Labels.tif','SL3D_Nuclei.csv','SL3D_Napari_Labels.tif','SL3D_Napari_Display.json','SL3D_Boundary_Review.json','SL3D_Settings.txt','COMPLETE.txt']),seconds:(S.nanoTime()-t)/1e9};stages.boundary=b;save();}
  nrStagePreview(root,o.result+'/SL3D_Labels.tif','Selected linked masks','labels');nrStagePreview(root,b.result+'/SL3D_Labels.tif','Refined linked masks','labels');
  var v=stages.v261;
  if(v){check(v.artifact);IJ.showStatus('NucRec3D: reusing 3D reconstruction');}
  else{var t=S.nanoTime(),dir=attempt('05_v261');var low=String(file(coarse).getParent())+'/Raw_Low_SliceLabels.tif';if(!exists(low))fail('Raw low-threshold slice labels are required for 3D reconstruction.');var result=callRun('sl3dfusion.SL3D261Workflow',[input,b.result+'/SL3D_Labels.tif'+'\t'+low+'\t'+norm,dir,'fixed']);v={result:result,artifact:artifact(result,['SL3D_Labels.tif','SL3D_Nuclei.csv','SL3D_Calibration.json','SL3D_Napari_Display.json','SL3D_Settings.txt','SL3D_Joint_Review.json','COMPLETE.txt']),seconds:(S.nanoTime()-t)/1e9};stages.v261=v;save();}
  b=v;nrStagePreview(root,v.result+'/SL3D_Labels.tif','Reconciled final masks','labels');
  if(sha(input)!==source.sha256)fail('Raw input changed during processing.');
  state.complete=true;state.last_run_seconds=(S.nanoTime()-started)/1e9;state.completed_utc=String(java.time.Instant.now());save();write(work+'/COMPLETE.txt','NucRec3D v2.6.3\nResult='+b.result+'\n');S.setProperty('sl3d.pipeline.result',b.result);IJ.showStatus('NucRec3D: exporting results');
 }catch(e){if(e.javaException)e.javaException.printStackTrace();throw e;}finally{loader.close();}
}

// Keep resumable intermediate data separate from the final, user-facing files.
function sl3dPipelineRun(root,input,output,fine,coarse) {
 var F=java.io.File,Files=java.nio.file.Files,S=java.lang.System,IJ=Packages.ij.IJ;
 function file(p){return new F(String(p));}
 function read(p){return String(new java.lang.String(Files.readAllBytes(file(p).toPath()),'UTF-8'));}
 function write(p,s){Files.write(file(p).toPath(),new java.lang.String(String(s)).getBytes('UTF-8'));}
 var folder=file(output),cache=file(output+'/.sl3d');
 if(!folder.isDirectory())throw new Error('Select an existing output folder.');
 if(!cache.exists()){
  var children=folder.list();
  for(var i=0;i<children.length;i++)if(String(children[i])!=='.DS_Store')throw new Error('Choose an empty output folder for a new run.');
  if(!cache.mkdir())throw new Error('Cannot create intermediate-data folder.');
 }
 sl3dAnalysisRun(root,input,String(cache.getCanonicalPath()),fine,coarse);
 var source=String(S.getProperty('sl3d.pipeline.result')),dest=file(output+'/Results');
 S.clearProperty('sl3d.pipeline.result');
 // Publish atomically. Refuse to overwrite an unrelated result folder.
 var receipt=cache.toPath().resolve('public_export.json'),files=['SL3D_Labels.tif','SL3D_Nuclei.csv','SL3D_Calibration.json','SL3D_Settings.txt'];
 function sha(p){var md=java.security.MessageDigest.getInstance('SHA-256'),stream=new java.io.BufferedInputStream(new java.io.FileInputStream(String(p))),buf=java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE,1048576);try{var n;while((n=stream.read(buf))>0)md.update(buf,0,n);}finally{stream.close();}var bytes=md.digest(),s='';for(var k=0;k<bytes.length;k++)s+=('0'+(bytes[k]&255).toString(16)).slice(-2);return s;}
 if(dest.exists()){
  if(!Files.exists(receipt))throw new Error('Results already exists without a saved export record. Use a new output folder.');
  var saved=JSON.parse(read(String(receipt)));
  for(var k in saved.files)if(sha(String(dest)+'/'+k)!==saved.files[k])throw new Error('A result file has changed. Use a new output folder to preserve your edits.');
  S.setProperty('sl3d.pipeline.result',String(dest.getCanonicalPath()));return;
 }
 var staging=file(String(cache)+'/export_'+String(S.currentTimeMillis()));
 if(!staging.mkdir())throw new Error('Cannot create result folder.');
 Files.copy(file(source+'/SL3D_Labels.tif').toPath(),file(String(staging)+'/SL3D_Labels.tif').toPath());
 // Omit the constant internal method tag; preserve every nuclear measurement.
 var lines=read(source+'/SL3D_Nuclei.csv').trim().split(/\r?\n/),header=lines[0].split(','),qc=header.indexOf('QC'),clean=[];
 for(var j=0;j<lines.length;j++){if(lines[j]==='')continue;var cells=lines[j].split(',');if(qc>=0)cells.splice(qc,1);clean.push(cells.join(','));}
 write(String(staging)+'/SL3D_Nuclei.csv',clean.join('\n')+'\n');
 var old=JSON.parse(read(source+'/SL3D_Napari_Display.json'));
 var calibration={version:'2.6.1',axes:'ZYX',unit:'um',dtype:'uint16',background:0,labels:'SL3D_Labels.tif',shape_zyx:old.native_shape_zyx,scale_um_zyx:old.primary_scale_um_zyx,centroid_origin:'zero-based voxel coordinates',XY_border_policy:'Keep',Z_border_policy:'Keep',format:'ImageJ TIFF'};
 write(String(staging)+'/SL3D_Calibration.json',JSON.stringify(calibration,null,2)+'\n');
 write(String(staging)+'/SL3D_Settings.txt','SL3D_version=2.6.1\nMethod=Frozen C65_T_joint_anchor; physical 3D reconstruction, image-supported boundary and joint graph correspondence\nNucleus_channel=1\nXY_border_policy=Keep\nZ_border_policy=Keep\nLocal_normalization=true\nLocal_normalization_width_um=16.8688928704\nLocal_normalization_gamma=0.7\nDetection_sampling_XY_um=0.13,0.26\nDetection_blur_sigma_um=0.2\nBoundary_intensity_source=original_image\nBoundary_band_um=1.0\nContact_range_um=1.5\nFree_shape_weight=0.5\nSurface_regularization_um=0.15\nBoundary_smooth_sigma_um=0.2\nFree_shape_evidence_gate=clip(2*relative_signal,0,1)\nDeep_core_keep_um=1.0\nReconstruction_axial_completion_um=0.6\nReconstruction_hmax_um=0.2\nReconstruction_marker_radius_um=0.8\nReconstruction_min_volume_um3=25\nReconstruction_min_max_slice_area_um2=8\nC65_complete_fraction=0.65\nC65_substantial_parent_fraction=0.1\nC65_coexistence_um=0.3\nT_old_edge_fraction=0.2\nT_split_coverage=0.8\nT_seed_radius_um=0.5\nGT_used=false\n');
 var record={version:'2.6.1',source:source,files:{}};
 for(var n=0;n<files.length;n++)record.files[files[n]]=sha(String(staging)+'/'+files[n]);
 // Write the receipt first so a publication interrupted after the move is resumable.
 write(String(receipt),JSON.stringify(record,null,2)+'\n');
 Files.move(staging.toPath(),dest.toPath());
 S.setProperty('sl3d.pipeline.result',String(dest.getCanonicalPath()));IJ.showStatus('NucRec3D complete');
}
