// All helpers run inside the Fiji JVM. No process execution or external runtime.
function nrNativeCall(root,className,methodName,types,args) {
 var IJ=Packages.ij.IJ;
 var urls=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.net.URL'),4);
 urls[0]=new java.io.File(root+'support/sl3d-v2.jar').toURI().toURL();urls[1]=new java.io.File(root+'support/sl3d-object.jar').toURI().toURL();urls[2]=new java.io.File(root+'support/sl3d-boundary.jar').toURI().toURL();urls[3]=new java.io.File(root+'support/sl3d-v261.jar').toURI().toURL();
 var loader=new java.net.URLClassLoader(urls,IJ.getClassLoader());
 try {
  var c=loader.loadClass(className);
  var parameterTypes=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Class'),types.length);
  var values=java.lang.reflect.Array.newInstance(java.lang.Class.forName('java.lang.Object'),args.length);
  for(var i=0;i<types.length;i++){
   parameterTypes[i]=java.lang.Class.forName(types[i],true,IJ.getClassLoader());
   values[i]=args[i];
  }
  return c.getMethod(methodName,parameterTypes).invoke(null,values);
 }catch(error){
  IJ.log('NucRec3D native helper error: '+error);
  if(error.javaException)error.javaException.printStackTrace();
  throw error;
 }finally{loader.close();}
}
function nrNativeRepair(root,raw,before,highPath,folder) {
 var high=Packages.ij.IJ.openImage(highPath);
 if(high===null)throw new Error('High-probability label map missing: '+highPath);
 try {
  return nrNativeCall(root,'sl3dv2.SL3DNativeRepair','apply',
   ['ij.ImagePlus','ij.ImagePlus','ij.ImagePlus','java.lang.String'],[raw,before,high,new java.lang.String(folder)]);
 }finally{high.close();}
}
// IO repair r01: preserve the exact legacy encoder/labels, stage locally and copy via NIO.
function nrNativeSave(root,image,folder) {
 var Files=java.nio.file.Files,Paths=java.nio.file.Paths,IJ=Packages.ij.IJ;
 var target=Paths.get(String(folder)),tmp=null;
 function txt(path){return String(new java.lang.String(Files.readAllBytes(path),'UTF-8'));}
 function counts(s){var lines=String(s).trim().split(/\r?\n/),head=lines[0].replace(/^\uFEFF/,'').split(','),id=head.indexOf('Nucleus_ID'),vox=head.indexOf('Voxel_Count'),out={};if(id<0||vox<0)throw new Error('Missing nuclear ID/voxel count columns. CSV header: '+lines[0]);for(var j=1;j<lines.length;j++){if(!lines[j])continue;var row=lines[j].split(',');out[String(Number(row[id]))]=Number(row[vox]);}return out;}
 try {
  if(image===null)throw new Error('Quantified label image is unavailable before TIFF export');
  Files.createDirectories(target);tmp=Files.createTempDirectory('nucrec3d_export_');
  var result=nrNativeCall(root,'sl3dfusion.SL3D261IO','saveLegacyImage',['ij.ImagePlus','java.lang.String'],[image,new java.lang.String(String(tmp))]);
  var csv=target.resolve('SL3D_Nuclei.csv');
  if(Files.exists(csv)){var before=counts(txt(csv)),after=counts(txt(tmp.resolve('SL3D_Nuclei.csv')));var n=0,m=0;for(var key in before){n++;if(!(key in after)||Math.abs(before[key]-after[key])>0.01)throw new Error('Mask/CSV voxel counts differ for nucleus '+key);}for(var key in after)m++;if(n!==m)throw new Error('Mask/CSV nuclear counts differ');}
  var names=['SL3D_Labels.tif','SL3D_Napari_Labels.tif','SL3D_Napari_Display.json','SL3D_Calibration.json'];
  for(var i=0;i<names.length;i++){var dest=target.resolve(names[i]);Files.copy(tmp.resolve(names[i]),dest,java.nio.file.StandardCopyOption.REPLACE_EXISTING);if(Number(Files.size(dest))!==Number(Files.size(tmp.resolve(names[i]))))throw new Error('Incomplete export copy: '+names[i]);}
  Files.write(target.resolve('NucRec3D_Export_IO_r01.txt'),new java.lang.String('Legacy encoder unchanged; local temporary staging and NIO copy; saved CSV preserved; mask/CSV counts verified.\n').getBytes('UTF-8'));
  var list=tmp.toFile().listFiles();for(var j=0;j<list.length;j++)Files.delete(list[j].toPath());Files.delete(tmp);
  return String(target.resolve('SL3D_Labels.tif'));
 }catch(error){
  var detail=String(error),ex=error.javaException||error;try{var sw=new java.io.StringWriter(),pw=new java.io.PrintWriter(sw);ex.printStackTrace(pw);pw.flush();detail+='\n'+String(sw);}catch(ignore){}
  IJ.log('NucRec3D TIFF export error: '+detail);try{Files.write(target.resolve('NucRec3D_Export_Error.txt'),new java.lang.String(detail+'\nTemporary folder: '+tmp+'\n').getBytes('UTF-8'));}catch(ignore){}throw error;
 }
}
