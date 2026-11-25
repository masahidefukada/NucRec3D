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
function nrNativeSave(root,image,folder) {
 return nrNativeCall(root,'sl3dfusion.SL3D261IO','saveLegacyImage',
  ['ij.ImagePlus','java.lang.String'],[image,new java.lang.String(folder)]);
}
