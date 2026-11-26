// Mac public export interface: NucRec3D filenames; legacy engine filenames stay internal.
function nrChooseRunFolder(input) {
 var forced=java.lang.System.getProperty('nucrec3d.batch.work');if(forced!=null){java.lang.System.setProperty('nucrec3d.macro.work',String(forced)+java.io.File.separator);return String(forced);}
 var d=new Packages.ij.gui.GenericDialog('NucRec3D - Output folder');
 d.addDirectoryField('Output parent folder (optional)','');d.addCheckbox('Resume existing run folder',false);
 d.addMessage('Blank: create a new result folder beside the input image.\nFor resume, select the previous run folder; calibration must be unchanged.');d.setOKLabel('Start analysis');d.showDialog();
 if(d.wasCanceled())throw new Error('Cancelled before analysis.');
 var value=String(d.getNextString()).trim(),resume=d.getNextBoolean(),Files=java.nio.file.Files,Paths=java.nio.file.Paths;
 if(resume&&value=='')throw new Error('Select a previous run folder to resume.');
 var parent=value==''?Paths.get(String(input)).toAbsolutePath().getParent():Paths.get(value).toAbsolutePath();
 if(!Files.isDirectory(parent)||!Files.isWritable(parent))throw new Error('Output folder must exist and be writable.');
 var work=resume?parent:nrCreateDatedRun(parent,'Single');
 java.lang.System.setProperty('nucrec3d.macro.work',String(work.toAbsolutePath())+java.io.File.separator);java.lang.System.setProperty('nucrec3d.batch.preview.folder',String(work.resolve('Previews').resolve('Single_image')));return String(work);
}
function nrExporter(root) {
 var path=new java.io.File(String(root),'support/nucrec3d-export.jar'),key='nucrec3d.export.loader.'+path.getCanonicalPath()+'.'+path.lastModified();
 var props=java.lang.System.getProperties(),loader=props.get(key);
 if(loader==null){var urls=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.net.URL'),1);urls[0]=path.toURI().toURL();loader=new java.net.URLClassLoader(urls,Packages.ij.IJ.getClassLoader());props.put(key,loader);}
 return loader.loadClass('org.nucrec3d.v263.ExportBridge');
}
function nrExportResult(root,result,raw,output) {
 var types=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Class'),3),args=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Object'),3),values=[result,raw,output];
 for(var i=0;i<3;i++){types[i]=java.lang.Class.forName('java.lang.String');args[i]=new java.lang.String(String(values[i]));}
 var saved=String(nrExporter(root).getMethod('exportMacro',types).invoke(null,args));java.lang.System.setProperty('nucrec3d.macro.outputs',saved);return saved;
}
