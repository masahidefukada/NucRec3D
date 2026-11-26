// Human-readable local date/time; atomic creation never overwrites an existing run.
function nrCreateDatedRun(parent,mode){
 var Files=java.nio.file.Files,fmt=java.time.format.DateTimeFormatter.ofPattern('yyyyMMdd_HHmm');
 var stamp=java.time.LocalDateTime.now().format(fmt),base='NucRec3D_'+mode+'_'+stamp;
 for(var n=1;n<10000;n++){var name=base+(n==1?'':'_'+(n<10?'00'+n:(n<100?'0'+n:String(n)))),path=parent.resolve(name);
  try{return Files.createDirectory(path);}catch(e){if(Files.exists(path))continue;throw e;}
 }throw new Error('Too many runs in the same minute; select another output folder.');
}
