// Shared by Mac and Windows; load the bundled Java-8-compatible helper without installing plugins.
var S=java.lang.System, WM=Packages.ij.WindowManager;
var urls=java.lang.reflect.Array.newInstance(java.lang.Class.forName("java.net.URL"),1);
urls[0]=new java.io.File(String(S.getProperty('sl3dv2.root'))+'support/sl3d-v2.jar').toURI().toURL();
var loader=new java.net.URLClassLoader(urls,Packages.ij.IJ.getClassLoader());
try {
 var cls=loader.loadClass('sl3dv2.SL3DLocalNormalization');
 var types=java.lang.reflect.Array.newInstance(java.lang.Class.forName("java.lang.Class"),4);
 types[0]=java.lang.Class.forName('ij.ImagePlus',true,Packages.ij.IJ.getClassLoader());
 types[1]=java.lang.Double.TYPE;types[2]=java.lang.Double.TYPE;types[3]=java.lang.Class.forName('java.lang.String');
 var args=java.lang.reflect.Array.newInstance(java.lang.Class.forName("java.lang.Object"),4);
 args[0]=WM.getImage(parseInt(String(S.getProperty('sl3dv2.rawID'))));
 args[1]=java.lang.Double.valueOf(String(S.getProperty('sl3dv2.blockUm')));
 args[2]=java.lang.Double.valueOf(String(S.getProperty('sl3dv2.gamma')));
 args[3]=String(S.getProperty('sl3dv2.output'));
 var out=cls.getMethod('apply',types).invoke(null,args);out.show();
}finally{loader.close();}
