// Calibration input wrapper only. No resampling, intensity processing, or engine changes.
function nrPrepareCalibratedInput(input, folder, sx, sy, sz) {
 var IJ=Packages.ij.IJ, Files=java.nio.file.Files, Paths=java.nio.file.Paths;
 function fail(s){throw new Error('NucRec3D calibration: '+s);}
 var scales=[Number(sx),Number(sy),Number(sz)];
 for(var k=0;k<3;k++)if(!isFinite(scales[k])||scales[k]<=0)fail('Enter positive finite X, Y and Z voxel sizes in micrometers.');
 if(Math.abs(scales[0]-scales[1])/scales[0]>.01)fail('The current engine requires square XY pixels (within 1%). No automatic resampling is applied.');
 var dest=Paths.get(String(folder));if(Files.exists(dest))fail('Use a new empty output folder for manual calibration.');
 var options=new Packages.loci.plugins.in.ImporterOptions();options.setId(String(input));options.setQuiet(true);options.setWindowless(true);
 var reader=new Packages.loci.formats.ImageReader();
 try {reader.setId(String(input));if(reader.getSeriesCount()!=1||reader.getSizeC()!=1||reader.getSizeT()!=1||reader.getSizeZ()<2||reader.isRGB())fail('One nuclear channel, one series, one timepoint and multiple Z planes are required.');}finally{reader.close();}
 function digest(im){
  var md=java.security.MessageDigest.getInstance('SHA-256'),bits=im.getBitDepth();
  for(var z=1;z<=im.getStackSize();z++){
   var pixels=im.getStack().getPixels(z),bb=java.nio.ByteBuffer.allocate(pixels.length*bits/8);
   if(bits==8)bb.put(pixels);else if(bits==16)bb.asShortBuffer().put(pixels);else if(bits==32)bb.asFloatBuffer().put(pixels);else fail('Only 8, 16 and 32-bit grayscale inputs are supported.');
   md.update(bb.array());
  }
  var b=md.digest(),s='';for(var j=0;j<b.length;j++)s+=('0'+(b[j]&255).toString(16)).slice(-2);return s;
 }
 function fileSha(p){var md=java.security.MessageDigest.getInstance('SHA-256'),stream=new java.io.BufferedInputStream(new java.io.FileInputStream(String(p))),b=java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE,1048576);try{var n;while((n=stream.read(b))>0)md.update(b,0,n);}finally{stream.close();}var h=md.digest(),s='';for(var j=0;j<h.length;j++)s+=('0'+(h[j]&255).toString(16)).slice(-2);return s;}
 var images=Packages.loci.plugins.BF.openImagePlus(options);if(images.length!=1) {for(var n=0;n<images.length;n++)images[n].close();fail('One image series required.');}
 var im=images[0],tmp=null,check=null;
 try {
  if(im.getWidth()*im.getHeight()*im.getStackSize()*im.getBitDepth()/8>1900000000)fail('Calibrated input copy exceeds the supported TIFF size; provide a calibrated OME-TIFF instead.');
  var before=digest(im),old=im.getCalibration(),oldScale=[old.pixelWidth,old.pixelHeight,old.pixelDepth],oldUnit=String(old.getUnit());
  var c=old.copy();c.setUnit('um');c.pixelWidth=scales[0];c.pixelHeight=scales[1];c.pixelDepth=scales[2];im.setCalibration(c);
  tmp=Files.createTempFile('NucRec3D_calibrated_', '.ome.tif');Files.delete(tmp);
  var metadata=Packages.loci.formats.MetadataTools.createOMEXMLMetadata(),bits=im.getBitDepth(),type=bits==8?'uint8':bits==16?'uint16':'float';
  Packages.loci.formats.MetadataTools.populateMetadata(metadata,0,'NucRec3D calibrated input',false,'XYZCT',type,im.getWidth(),im.getHeight(),im.getStackSize(),1,1,1);
  metadata.setPixelsPhysicalSizeX(new Packages.ome.units.quantity.Length(scales[0],Packages.ome.units.UNITS.MICROMETER),0);
  metadata.setPixelsPhysicalSizeY(new Packages.ome.units.quantity.Length(scales[1],Packages.ome.units.UNITS.MICROMETER),0);
  metadata.setPixelsPhysicalSizeZ(new Packages.ome.units.quantity.Length(scales[2],Packages.ome.units.UNITS.MICROMETER),0);
  var writer=new Packages.loci.formats.out.OMETiffWriter();
  try{writer.setMetadataRetrieve(metadata);writer.setBigTiff(true);writer.setId(String(tmp));
   for(var z=1;z<=im.getStackSize();z++){var pixels=im.getStack().getPixels(z),bb=java.nio.ByteBuffer.allocate(pixels.length*bits/8);
    if(bits==8)bb.put(pixels);else if(bits==16)bb.asShortBuffer().put(pixels);else bb.asFloatBuffer().put(pixels);writer.saveBytes(z-1,bb.array());}
  }finally{writer.close();}
  var checkOptions=new Packages.loci.plugins.in.ImporterOptions();checkOptions.setId(String(tmp));checkOptions.setQuiet(true);checkOptions.setWindowless(true);
  var readback=Packages.loci.plugins.BF.openImagePlus(checkOptions);if(readback.length!=1)fail('Cannot verify saved calibration.');check=readback[0];
  if(check.getWidth()!=im.getWidth()||check.getHeight()!=im.getHeight()||check.getStackSize()!=im.getStackSize()||check.getBitDepth()!=im.getBitDepth()||digest(check)!=before)fail('Saved image pixels differ from the original.');
  var cc=check.getCalibration(),values=[cc.pixelWidth,cc.pixelHeight,cc.pixelDepth],unit=String(cc.getUnit());
  if(unit!='um'&&unit!='µm'&&unit!='micron')fail('Saved calibration units could not be verified.');
  for(var j=0;j<3;j++)if(Math.abs(values[j]-scales[j])>1e-7*Math.max(scales[j],1))fail('Saved voxel sizes differ from the entered values.');
  Files.createDirectories(dest);var out=dest.resolve('Calibrated_input.ome.tif');Files.copy(tmp,out);
  if(fileSha(out)!=fileSha(tmp))fail('Calibrated input copy failed verification.');
  var provenance={source_image:String(Paths.get(String(input)).toAbsolutePath()),source_file_sha256:fileSha(input),calibrated_image:String(out.toAbsolutePath()),calibrated_file_sha256:fileSha(out),calibration_source:'user-entered',unit:'um',voxel_size_xyz:scales,original_voxel_size_xyz:oldScale,original_unit:oldUnit,pixel_sha256:before,pixels_verified_identical:true,resampled:false,created_utc:String(java.time.Instant.now())};
  Files.write(dest.resolve('User_Calibration.json'),new java.lang.String(JSON.stringify(provenance,null,2)+'\n').getBytes('UTF-8'));
  java.lang.System.setProperty('nucrec3d.calibrated.input',String(out.toAbsolutePath()));return String(out.toAbsolutePath());
 } finally {im.close();if(check!=null)check.close();if(tmp!=null)Files.deleteIfExists(tmp);}
}

// Reject missing physical metadata before Bio-Formats substitutes default spacing.
function nrValidateCalibratedInput(input) {
 var lower=String(input).toLowerCase();
 if(/\.tiff?$/.test(lower)){
  var stream=new Packages.loci.common.RandomAccessInputStream(String(input));
  try{var parser=new Packages.loci.formats.tiff.TiffParser(stream),comment=String(parser.getFirstIFD().getComment()||'');
   if(comment.indexOf('ImageJ=')==0&&(!/(?:^|\n)unit=(?!pixels?(?:\r?\n|$))[^\r\n]+/.test(comment)||!/(?:^|\n)spacing=[^\r\n]+/.test(comment)))throw new Error('NucRec3D: missing physical voxel calibration in ImageJ TIFF. Confirm or correct the voxel sizes before starting.');
  }finally{stream.close();}
 }

 var meta=Packages.loci.formats.MetadataTools.createOMEXMLMetadata(),reader=new Packages.loci.formats.ImageReader();reader.setMetadataStore(meta);
 try {
  reader.setId(String(input));
  if(reader.getSeriesCount()!=1||reader.getSizeC()!=1||reader.getSizeT()!=1||reader.getSizeZ()<2||reader.isRGB())throw new Error('NucRec3D: select one nuclear channel, one series, one timepoint and a Z stack.');
  var lengths=[meta.getPixelsPhysicalSizeX(0),meta.getPixelsPhysicalSizeY(0),meta.getPixelsPhysicalSizeZ(0)];
  for(var j=0;j<3;j++){
   if(lengths[j]==null)throw new Error('NucRec3D: missing physical voxel size in acquisition metadata. Confirm or correct X, Y and Z in the voxel-size review dialog.');
   var value=lengths[j].value(Packages.ome.units.UNITS.MICROMETER);if(value==null||!isFinite(Number(value))||Number(value)<=0)throw new Error('NucRec3D: invalid physical voxel size; enter valid sizes manually.');
  }
 } finally {reader.close();}
}

// Read explicit physical metadata before allowing the user to confirm or correct it.
function nrReadInputCalibration(input) {
 var meta=Packages.loci.formats.MetadataTools.createOMEXMLMetadata(),reader=new Packages.loci.formats.ImageReader();reader.setMetadataStore(meta);
 var result={xyz:['','',''],unit:'um',shape_zyx:[],source:'image metadata'};
 try {
  reader.setId(String(input));
  if(reader.getSeriesCount()!=1||reader.getSizeC()!=1||reader.getSizeT()!=1||reader.getSizeZ()<2||reader.isRGB())throw new Error('NucRec3D: select one nuclear channel, one series, one timepoint and multiple optical sections.');
  result.shape_zyx=[reader.getSizeZ(),reader.getSizeY(),reader.getSizeX()];
  var lengths=[meta.getPixelsPhysicalSizeX(0),meta.getPixelsPhysicalSizeY(0),meta.getPixelsPhysicalSizeZ(0)];
  for(var k=0;k<3;k++)if(lengths[k]!=null){var value=lengths[k].value(Packages.ome.units.UNITS.MICROMETER);if(value!=null&&isFinite(Number(value))&&Number(value)>0)result.xyz[k]=String(Number(value));}
 } finally {reader.close();}
 if(/\.tiff?$/.test(String(input).toLowerCase())){
  var stream=new Packages.loci.common.RandomAccessInputStream(String(input));
  try{var comment=String(new Packages.loci.formats.tiff.TiffParser(stream).getFirstIFD().getComment()||'');
   if(comment.indexOf('ImageJ=')==0){
    if(!/(?:^|\n)unit=(?!pixels?(?:\r?\n|$))[^\r\n]+/.test(comment))result.xyz=['','',''];
    if(!/(?:^|\n)spacing=[^\r\n]+/.test(comment))result.xyz[2]='';
   }
  }finally{stream.close();}
 }
 return result;
}
function nrReviewInputCalibration(input, buttonLabel) {
 java.lang.System.clearProperty('nucrec3d.calibration.review');
 var detected=nrReadInputCalibration(input),v=detected.xyz;
 var missing=v[0]==''||v[1]==''||v[2]=='';
 var d=new Packages.ij.gui.GenericDialog('NucRec3D 2.6.3 - Confirm voxel sizes');
 d.addMessage('Image: '+new java.io.File(String(input)).getName()+'\nStack (Z x Y x X): '+detected.shape_zyx.join(' x ')+'\nValues are in micrometers (μm).');
 d.addMessage(missing?'Physical metadata are incomplete. Fill in all missing values from acquisition records.':'Voxel sizes were read from image metadata. Confirm them or correct any inaccurate values.');
 d.addStringField('X voxel size (μm)',v[0],24);d.addStringField('Y voxel size (μm)',v[1],24);d.addStringField('Z spacing between optical sections (μm)',v[2],24);
 d.addMessage('X and Y must agree within 1%. Corrected values are applied to a separate copy.\nThe original image and its pixels are preserved.');
 d.setOKLabel(buttonLabel==null?'Start analysis':String(buttonLabel));d.showDialog();if(d.wasCanceled())throw new Error('NucRec3D: cancelled before analysis.');
 var values=[String(d.getNextString()).trim(),String(d.getNextString()).trim(),String(d.getNextString()).trim()],manual=missing;
 for(var k=0;k<3;k++){if(values[k]==''||!isFinite(Number(values[k]))||Number(values[k])<=0)throw new Error('NucRec3D: positive finite X, Y and Z values are required.');if(Number(values[k])!=Number(v[k]))manual=true;}
 if(Math.abs(Number(values[0])-Number(values[1]))/Number(values[0])>.01)throw new Error('NucRec3D: X and Y must agree within 1%.');
 var record={detected_xyz:v,xyz:values,manual:manual,unit:'um',shape_zyx:detected.shape_zyx};
 java.lang.System.setProperty('nucrec3d.calibration.review',JSON.stringify(record));
 java.lang.System.setProperty('nucrec3d.calibration.manual',String(manual));
 for(var k=0;k<3;k++)java.lang.System.setProperty('nucrec3d.calibration.xyz'+k,values[k]);
 return record;
}
