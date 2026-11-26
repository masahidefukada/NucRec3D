function nrSingleInteractive(root,input,show,save){
 var S=java.lang.System,Files=java.nio.file.Files,Paths=java.nio.file.Paths;
 try{
  S.setProperty('nucrec3d.batch.preview',String(show));S.setProperty('nucrec3d.batch.preview.save',String(save));S.clearProperty('nucrec3d.macro.outputs');
  var script=String(new java.lang.String(Files.readAllBytes(Paths.get(String(root),'support/single_file.ijm')),'UTF-8'));
  function q(s){return '"'+String(s).replace(/\\/g,'\\\\').replace(/"/g,'\\"')+'"';}
  script=script.replace('root=File.getParent(getInfo("macro.filepath"))+File.separator;','root='+q(String(root)+java.io.File.separator)+';').replace('input=File.openDialog("Select a single-channel nuclear image");','input='+q(input)+';');
  var interpreter=new Packages.ij.macro.Interpreter();interpreter.setIgnoreErrors(true);interpreter.run(script);var error=interpreter.getErrorMessage();if(error!=null)throw new Error(String(error));if(S.getProperty('nucrec3d.macro.outputs')==null)throw new Error('No verified export produced.');
 }finally{S.clearProperty('nucrec3d.batch.preview');S.clearProperty('nucrec3d.batch.preview.save');S.clearProperty('nucrec3d.batch.preview.folder');}
}
