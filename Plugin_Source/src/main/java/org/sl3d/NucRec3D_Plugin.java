package org.sl3d;

import ij.*;
import ij.gui.GenericDialog;
import ij.measure.Calibration;
import ij.plugin.PlugIn;
import ij.plugin.frame.RoiManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.google.gson.*;
import loci.formats.ImageReader;
import loci.formats.MetadataTools;
import loci.formats.meta.IMetadata;
import loci.formats.out.OMETiffWriter;
import ome.units.UNITS;
import ome.units.quantity.Length;

/** NucRec3D v2.6.3 Fiji interface and calibrated export. */
public final class NucRec3D_Plugin implements PlugIn {
 public static final String VERSION="2.6.3", ENGINE="2.6.3";
 private static final AtomicBoolean BUSY=new AtomicBoolean();
 private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().serializeSpecialFloatingPointValues().create();
 public static final class Options {
  public boolean summary=true,nuclei=true,png=true,labels=true,uint32=false,shape=false;
 }
 @Override public void run(String argument) {
  if(!BUSY.compareAndSet(false,true)){IJ.error("NucRec3D","A NucRec3D task is already running.");return;}
  try {
   System.setProperty("nucrec3d.frontend","plugin");
   if("export".equals(argument)){runExistingExport();return;}
   Path temp=Files.createTempDirectory("NR3D_263_");
   Path engine=extractEngine(IJ.isMacOSX()?"MacPython":"Windows",temp);
   runUnified(engine,IJ.isMacOSX()?"Mac":"Windows");
  }catch(Exception e){IJ.log("NucRec3D error: "+e);IJ.error("NucRec3D",e.getMessage()==null?e.toString():e.getMessage());}
  finally{System.clearProperty("nucrec3d.frontend");BUSY.set(false);IJ.showStatus("NucRec3D finished");}
 }
 public static String runUnified(Path engine,String os)throws Exception {
  if(WindowManager.getImageCount()>0)throw new IllegalArgumentException("Save and close image windows before segmentation.");
  RoiManager rm=RoiManager.getInstance();if(rm!=null&&rm.getCount()>0)throw new IllegalArgumentException("Save and clear ROI Manager before segmentation.");
  String script=new String(Files.readAllBytes(engine.resolve("NucRec3D_ver2_6_3_"+os+".ijm")),StandardCharsets.UTF_8);
  script=script.replace("root=File.getParent(getInfo(\"macro.filepath\"))+File.separator;","root="+JSON.toJson(engine.toString()+File.separator)+";");
  return IJ.runMacro(script,ij.Macro.getOptions());
 }
 static Path datedRun(Path parent,String mode)throws IOException {
  String base="NucRec3D_"+mode+"_"+java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"));
  for(int n=1;n<10000;n++){Path path=parent.resolve(base+(n==1?"":String.format(Locale.ROOT,"_%03d",n)));try{return Files.createDirectory(path);}catch(FileAlreadyExistsException e){}}
  throw new IOException("Too many runs in the same minute.");
 }
 static void runExistingExport()throws Exception {
  GenericDialog d=new GenericDialog("NucRec3D 2.6.3 - Export existing labels");d.addFileField("Existing NucRec3D_Labels.tif","");d.addDirectoryField("Output parent folder (optional)","");
  d.addCheckbox("Image summary CSV",true);d.addCheckbox("Per-nucleus measurements CSV",true);d.addCheckbox("QC and colored mask projection PNGs",true);d.addCheckbox("3D labels TIFF",true);d.addCheckbox("3D labels OME-TIFF (uint32)",false);d.addCheckbox("Detailed morphology CSV",false);d.showDialog();if(d.wasCanceled())return;
  Path input=Paths.get(d.getNextString()).toAbsolutePath();Path parent=resolveOutputParent(input,d.getNextString());Options o=new Options();o.summary=d.getNextBoolean();o.nuclei=d.getNextBoolean();o.png=d.getNextBoolean();o.labels=d.getNextBoolean();o.uint32=d.getNextBoolean();o.shape=d.getNextBoolean();
  if(!Files.isRegularFile(input)||!(input.getFileName().toString().equals("NucRec3D_Labels.tif")||input.getFileName().toString().equals("SL3D_Labels.tif")))throw new IllegalArgumentException("Select the primary NucRec3D_Labels.tif (or legacy SL3D_Labels.tif).");
  if(!(o.summary||o.nuclei||o.png||o.labels||o.uint32||o.shape))throw new IllegalArgumentException("Select at least one output.");
  Path run=datedRun(parent,"Export");Path out=Files.createDirectory(run.resolve("Results"));exportResult(input.getParent(),null,out,o);write(run.resolve("COMPLETE.txt"),"NucRec3D 2.6.3 export complete\n");IJ.log("NucRec3D exported: "+out);
 }
 static Path resolveOutputParent(Path input,String value)throws IOException {
  Path output=value.trim().isEmpty()?input.toAbsolutePath().getParent():Paths.get(value.trim()).toAbsolutePath().normalize();
  if(output==null||!Files.isDirectory(output))throw new IOException("Select an existing output folder, or leave it blank to use the input image folder.");
  if(!Files.isWritable(output))throw new IOException("The output folder is not writable: "+output);
  return output;
 }
 static String scaleBarText(double value){return java.math.BigDecimal.valueOf(value).round(new java.math.MathContext(3)).stripTrailingZeros().toPlainString()+" μm";}
 static void drawScaleBar(java.awt.image.BufferedImage image,double[] s){
  int w=image.getWidth(),h=image.getHeight();java.awt.Graphics2D g=image.createGraphics();
  try{g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setColor(java.awt.Color.WHITE);g.setFont(new java.awt.Font("SansSerif",java.awt.Font.BOLD,Math.max(12,w/25)));double desired=w*s[0]*.15,power=Math.pow(10,Math.floor(Math.log10(desired))),bar=Math.floor(desired/power)*power;int pixels=Math.max(1,(int)Math.round(bar/s[0])),margin=Math.max(4,w/60),yy=h-margin-6;if(pixels+2*margin<w&&yy>20){g.fillRect(margin,yy,pixels,Math.max(2,h/200));g.drawString(scaleBarText(bar),margin,yy-4);}}finally{g.dispose();}
 }
 static JsonObject reviewInputCalibration(Path input,String backend)throws Exception {
  System.clearProperty("nucrec3d.calibration.review");
  String source;try(InputStream in=ownedResource("/engines/"+backend+"/support/calibration.js")){if(in==null)throw new IOException("Calibration helper missing");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)bytes.write(buffer,0,n);source=new String(bytes.toByteArray(),StandardCharsets.UTF_8);}
  String js=source+"\nnrReviewInputCalibration("+JSON.toJson(input.toAbsolutePath().toString())+");";
  IJ.runMacro("eval(\"script\","+JSON.toJson(js)+");");
  String review=System.getProperty("nucrec3d.calibration.review");if(review==null)throw new IllegalArgumentException("Analysis was not started: voxel sizes were not confirmed.");
  return JsonParser.parseString(review).getAsJsonObject();
 }
 static void preflight(Path input,String backend)throws Exception {preflight(input,backend,false);}
 static void preflight(Path input,String backend,boolean manualCalibration)throws Exception {
  if(backend.equals("MacPython"))Class.forName("Python_StarDist_Bridge",false,IJ.getClassLoader());
  else Class.forName("de.csbdresden.stardist.StarDist2D",false,IJ.getClassLoader());
  IMetadata inputMetadata=MetadataTools.createOMEXMLMetadata();ImageReader reader=new ImageReader();reader.setMetadataStore(inputMetadata);try{reader.setId(input.toString());if(!manualCalibration){validateImageJCalibration(input);Length[] sizes={inputMetadata.getPixelsPhysicalSizeX(0),inputMetadata.getPixelsPhysicalSizeY(0),inputMetadata.getPixelsPhysicalSizeZ(0)};for(Length size:sizes)if(size==null||size.value(UNITS.MICROMETER)==null||!Double.isFinite(size.value(UNITS.MICROMETER).doubleValue())||size.value(UNITS.MICROMETER).doubleValue()<=0)throw new IllegalArgumentException("Missing or invalid physical voxel size in metadata. Enable Enter voxel sizes manually.");}if(reader.getSeriesCount()!=1||reader.getSizeC()!=1||reader.getSizeT()!=1||reader.getSizeZ()<2||reader.isRGB())throw new IllegalArgumentException("Export one nuclear channel / one series / one timepoint as a calibrated Z stack first.");}finally{reader.close();}
  // Read calibration before opening the work folder or invoking detection.
  ImagePlus im=readImage(input);try{if(!manualCalibration)scale(im,null);}finally{im.close();}
 }
 static void validateImageJCalibration(Path input)throws Exception {
  String lower=input.toString().toLowerCase(Locale.ROOT);if(!(lower.endsWith(".tif")||lower.endsWith(".tiff")))return;
  try(loci.common.RandomAccessInputStream stream=new loci.common.RandomAccessInputStream(input.toString())){
   String comment=new loci.formats.tiff.TiffParser(stream).getFirstIFD().getComment();
   if(comment!=null&&comment.startsWith("ImageJ=")){
    boolean unit=false,spacing=false;for(String line:comment.split("\\r?\\n")){if(line.startsWith("unit=")){String u=line.substring(5).trim();unit=!u.isEmpty()&&!u.equalsIgnoreCase("pixel")&&!u.equalsIgnoreCase("pixels");}if(line.startsWith("spacing="))spacing=true;}
    if(!unit||!spacing)throw new IllegalArgumentException("Missing physical voxel calibration in ImageJ TIFF. Enable Enter voxel sizes manually.");
   }
  }
 }
 static InputStream ownedResource(String resource)throws Exception {
  String name=resource.startsWith("/")?resource.substring(1):resource;
  java.net.URL location=NucRec3D_Plugin.class.getProtectionDomain().getCodeSource().getLocation();
  if(!"file".equals(location.getProtocol()))throw new IOException("Cannot locate this plugin's own resource archive: "+location);
  Path source=Paths.get(location.toURI());
  if(Files.isDirectory(source)){Path entry=source.resolve(name).normalize();if(!entry.startsWith(source)||!Files.isRegularFile(entry))return null;return Files.newInputStream(entry);}
  final java.util.jar.JarFile jar=new java.util.jar.JarFile(source.toFile());java.util.jar.JarEntry entry=jar.getJarEntry(name);
  if(entry==null){jar.close();return null;}
  return new FilterInputStream(jar.getInputStream(entry)){public void close()throws IOException{try{super.close();}finally{jar.close();}}};
 }
 public static Path extractEngine(String platform,Path root)throws Exception {
  if(!platform.equals("Windows")&&!platform.equals("MacPython"))throw new IllegalArgumentException("Unknown backend");
  String prefix="/engines/"+platform+"/";
  Properties list=new Properties();try(InputStream in=ownedResource(prefix+"resources.properties")){if(in==null)throw new IOException("Bundled engine missing");list.load(in);}
  for(String name:list.stringPropertyNames()) {
   Path dest=root.resolve(name).normalize();if(!dest.startsWith(root))throw new IOException("Invalid bundled resource");
   Files.createDirectories(dest.getParent());try(InputStream in=ownedResource(prefix+name)){if(in==null)throw new IOException("Resource missing: "+name);Files.copy(in,dest);}
   if(!sha(dest).equals(list.getProperty(name)))throw new IOException("Engine checksum mismatch: "+name);
  }
  return root.toAbsolutePath();
 }
 public static Path runPipeline(Path root,Path input,Path work,String fine,String coarse)throws Exception {
  System.clearProperty("sl3d.pipeline.result");
  String js=new String(Files.readAllBytes(root.resolve("support/pipeline.js")),StandardCharsets.UTF_8)+"\nsl3dPipelineRun("+JSON.toJson(root.toString()+File.separator)+","+JSON.toJson(input.toAbsolutePath().toString())+","+JSON.toJson(work.toAbsolutePath().toString())+","+JSON.toJson(fine)+","+JSON.toJson(coarse)+");";
  String result=IJ.runMacro("setBatchMode(true);eval(\"script\","+JSON.toJson(js)+");setBatchMode(false);");
  String folder=System.getProperty("sl3d.pipeline.result");
  if(folder==null||folder.isEmpty()||(result!=null&&result.startsWith("[aborted]")))throw new IOException("NucRec3D pipeline failed. Inspect Log and work/pipeline.json.");
  return Paths.get(folder);
 }
 static ImagePlus readImage(Path path)throws Exception {
  loci.plugins.in.ImporterOptions options=new loci.plugins.in.ImporterOptions();options.setId(path.toString());options.setQuiet(true);options.setOpenAllSeries(false);options.setWindowless(true);
  ImagePlus[] images=loci.plugins.BF.openImagePlus(options);
  if(images.length!=1){for(ImagePlus im:images)im.close();throw new IllegalArgumentException("One image series required");}return images[0];
 }
 static double[] scale(ImagePlus im,Path sidecar)throws Exception {
  if(sidecar!=null&&!Files.isRegularFile(sidecar)&&Files.isRegularFile(sidecar.resolveSibling("SL3D_Calibration.json")))sidecar=sidecar.resolveSibling("SL3D_Calibration.json");
  if(sidecar!=null&&Files.isRegularFile(sidecar)) {
   JsonObject j=JsonParser.parseString(new String(Files.readAllBytes(sidecar),StandardCharsets.UTF_8)).getAsJsonObject();JsonArray a=j.getAsJsonArray("primary_scale_um_zyx");if(a==null)a=j.getAsJsonArray("scale_um_zyx");
   if(a!=null&&a.size()==3){double[] s={a.get(2).getAsDouble(),a.get(1).getAsDouble(),a.get(0).getAsDouble()};validScale(s);return s;}
  }
  Calibration c=im.getCalibration();String unit=c.getUnit().toLowerCase(Locale.ROOT);double factor;
  if(unit.equals("um")||unit.equals("µm")||unit.equals("μm")||unit.equals("micron")||unit.equals("microns")||unit.equals("micrometer")||unit.equals("micrometers"))factor=1;
  else if(unit.equals("nm"))factor=.001;else if(unit.equals("mm"))factor=1000;else throw new IllegalArgumentException("Physical calibration in um, nm or mm is required; found: "+unit);
  double[] s={c.pixelWidth*factor,c.pixelHeight*factor,c.pixelDepth*factor};validScale(s);return s;
 }
 static void validScale(double[] s){for(double v:s)if(!Double.isFinite(v)||v<=0)throw new IllegalArgumentException("Positive finite XYZ calibration required");}
 static void calibrate(ImagePlus im,double[] s){Calibration c=im.getCalibration();c.setUnit("um");c.pixelWidth=s[0];c.pixelHeight=s[1];c.pixelDepth=s[2];}
 public static String exportMacro(String resultPath,String rawPath,String outputPath)throws Exception {
  Path output=Paths.get(outputPath),result=Paths.get(resultPath);
  if(Files.exists(output)){
   Path manifest=output.resolve("FILE_SHA256.json");if(!Files.isRegularFile(manifest))throw new IOException("Existing export has no verification record. Use a new folder.");
   JsonObject hashes=JsonParser.parseString(new String(Files.readAllBytes(manifest),StandardCharsets.UTF_8)).getAsJsonObject();
   for(java.util.Map.Entry<String,JsonElement> entry:hashes.entrySet())if(!sha(output.resolve(entry.getKey())).equals(entry.getValue().getAsString()))throw new IOException("An exported file was edited. Preserve it and use a new folder.");
   Path exportedLabels=output.resolve("NucRec3D_Labels.tif");if(!Files.isRegularFile(exportedLabels))exportedLabels=output.resolve("SL3D_Labels.tif");
   if(!sha(exportedLabels).equals(sha(result.resolve("SL3D_Labels.tif"))))throw new IOException("Existing export differs from the result.");
  }else{Files.createDirectory(output);exportResult(result,Paths.get(rawPath),output,new Options());}
  return output.toAbsolutePath().toString();
 }
 public static Map<String,Object> exportResult(Path result,Path raw,Path output,Options options)throws Exception {
  if(!Files.isDirectory(output))throw new IllegalArgumentException("Output directory required");
  try(java.util.stream.Stream<Path> children=Files.list(output)){if(children.findAny().isPresent())throw new IllegalArgumentException("Export folder must be empty");}
  Path source=result.resolve("NucRec3D_Labels.tif");if(!Files.isRegularFile(source))source=result.resolve("SL3D_Labels.tif");if(!Files.isRegularFile(source))throw new IOException("Select SL3D_Labels.tif in an existing result folder");
  ImagePlus labels=IJ.openImage(source.toString());if(labels==null)throw new IOException("Cannot read labels");
  try {
   if(labels.getBitDepth()!=16||labels.getNChannels()!=1||labels.getNFrames()!=1)throw new IllegalArgumentException("Existing NucRec3D uint16 single-channel labels required");
   double[] s=scale(labels,Files.isRegularFile(result.resolve("NucRec3D_Calibration.json"))?result.resolve("NucRec3D_Calibration.json"):result.resolve("SL3D_Napari_Display.json"));calibrate(labels,s);
   int w=labels.getWidth(),h=labels.getHeight(),nz=labels.getStackSize();
   TreeMap<Integer,Stats> nuclei=new TreeMap<Integer,Stats>();
   for(int z=0;z<nz;z++){short[] pixels=(short[])labels.getStack().getPixels(z+1);for(int y=0;y<h;y++)for(int x=0;x<w;x++) {
    int id=pixels[y*w+x]&65535;if(id==0)continue;Stats t=nuclei.get(id);if(t==null){t=new Stats(id);nuclei.put(id,t);}t.add(x,y,z,w,h,nz,s);
   }}
   if(options.nuclei)write(output.resolve("NucRec3D_Nuclei.csv"),measurements(nuclei,s,false));
   if(options.shape)write(output.resolve("NucRec3D_Morphology.csv"),measurements(nuclei,s,true));
   List<Double> volumes=new ArrayList<Double>();double sum=0;int xy=0,zb=0;for(Stats t:nuclei.values()){double v=t.n*s[0]*s[1]*s[2];sum+=v;volumes.add(v);if(t.xy)xy++;if(t.zb)zb++;}Collections.sort(volumes);int n=volumes.size();
   if(options.summary)write(output.resolve("NucRec3D_Summary.csv"),"Nuclei_count,Mean_observed_volume_um3,Median_observed_volume_um3,Total_observed_volume_um3,Touches_XY_count,Touches_Z_count,X_um,Y_um,Z_um,Image_X_pixels,Image_Y_pixels,Image_Z_slices\n"+n+","+(n==0?"":fmt(sum/n))+","+(n==0?"":fmt(n%2==1?volumes.get(n/2):(volumes.get(n/2-1)+volumes.get(n/2))/2))+","+fmt(sum)+","+xy+","+zb+","+fmt(s[0])+","+fmt(s[1])+","+fmt(s[2])+","+w+","+h+","+nz+"\n");
   if(options.labels)Files.copy(source,output.resolve("NucRec3D_Labels.tif")); // Preserve validated engine pixels/IDs; avoid a second ImageJ TIFF save.
   if(options.uint32)saveUInt32(labels,s,output.resolve("NucRec3D_Labels_uint32.ome.tif"));
   String preview=options.png?saveProjection(labels,raw,s,output):"disabled";
   String sourceEngine="unknown";Path settings=Files.isRegularFile(result.resolve("NucRec3D_Settings.txt"))?result.resolve("NucRec3D_Settings.txt"):result.resolve("SL3D_Settings.txt");if(Files.isRegularFile(settings))for(String line:Files.readAllLines(settings,StandardCharsets.UTF_8))if(line.startsWith("Macro_version="))sourceEngine=line.substring(14);else if(line.startsWith("SL3D_version="))sourceEngine=line.substring(13);else if(line.startsWith("Segmentation_engine_version="))sourceEngine=line.substring("Segmentation_engine_version=".length());
   Map<String,Object> provenance=map("plugin_version",VERSION,"frontend",System.getProperty("nucrec3d.frontend","macro"),"segmentation_engine",VERSION,"source_result",result.toAbsolutePath().toString(),"source_labels_sha256",sha(source),"nuclei_count",n,"options",options,"axes","ZYX","scale_um_zyx",new double[]{s[2],s[1],s[0]},"centroid_origin","zero-based voxel centers; no stage-coordinate offset","XY_border_policy","Keep","Z_border_policy","Keep","volume_definition","observed within imaged stack; truncated nuclei are retained","detailed_shape_definition","equivalent-sphere diameter, occupied bounding box lengths, covariance equivalent-ellipsoid axes including voxel second moments; no surface-area/sphericity estimate","preview",preview,"created_utc",java.time.Instant.now().toString());
   provenance.put("mask_projection",options.png?"NucRec3D_Mask_Projection.png: nearest occupied Z plane per XY pixel; overlaps are hidden":"disabled");
   if(raw!=null)provenance.put("raw_input",map("path",raw.toAbsolutePath().toString(),"sha256",sha(raw)));
   write(output.resolve("NucRec3D_Calibration.json"),JSON.toJson(map("version",VERSION,"axes","ZYX","unit","um","scale_um_zyx",new double[]{s[2],s[1],s[0]},"shape_zyx",new int[]{nz,h,w},"labels",options.labels?"NucRec3D_Labels.tif":null,"dtype","uint16","XY_border_policy","Keep","Z_border_policy","Keep"))+"\n");
   if(Files.isRegularFile(result.resolve("SL3D_Nuclei.csv")))Files.copy(result.resolve("SL3D_Nuclei.csv"),output.resolve("NucRec3D_Engine_Nuclei.csv"));
   for(String name:new String[]{"SL3D_Settings.txt","SL3D_Object_Review.json","SL3D_Joint_Review.json"}){Path file=result.resolve(name);if(!Files.isRegularFile(file))file=result.resolve(name.replaceFirst("^SL3D_","NucRec3D_"));if(Files.isRegularFile(file)){Path target=output.resolve(name.replaceFirst("^SL3D_","NucRec3D_"));if(name.equals("SL3D_Settings.txt")){String text=new String(Files.readAllBytes(file),StandardCharsets.UTF_8).replaceAll("(?m)^(?:SL3D_version|Segmentation_engine_version|Macro_version)=[^\\r\\n]*(?:\\r?\\n|$)","");if(!text.startsWith("NucRec3D_version="))text="NucRec3D_version="+VERSION+"\n"+text;write(target,text);}else Files.copy(file,target);}}
   Path bundled=output.getParent().resolve("engine/FILE_SHA256.json");if(Files.isRegularFile(bundled))Files.copy(bundled,output.resolve("Engine_FILE_SHA256.json"));
   write(output.resolve("NucRec3D_Run.json"),JSON.toJson(provenance)+"\n");
   Map<String,String> hashes=new TreeMap<String,String>();try(java.util.stream.Stream<Path> files=Files.list(output)){for(Iterator<Path> it=files.iterator();it.hasNext();){Path p=it.next();if(Files.isRegularFile(p))hashes.put(p.getFileName().toString(),sha(p));}}
   write(output.resolve("FILE_SHA256.json"),JSON.toJson(hashes)+"\n");return provenance;
  } finally{labels.close();}
 }
 static final class Stats {
  int id;long n;boolean xy,zb;double[] sums=new double[3];double[][] products=new double[3][3];int[] min={Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE},max={-1,-1,-1};
  Stats(int id){this.id=id;}
  void add(int x,int y,int z,int w,int h,int nz,double[] s){n++;xy|=x==0||y==0||x==w-1||y==h-1;zb|=z==0||z==nz-1;int[] v={x,y,z};for(int a=0;a<3;a++){sums[a]+=v[a]*s[a];min[a]=Math.min(min[a],v[a]);max[a]=Math.max(max[a],v[a]);for(int b=0;b<3;b++)products[a][b]+=v[a]*s[a]*v[b]*s[b];}}
 }
 static String measurements(Map<Integer,Stats> all,double[] s,boolean shape) {
  StringBuilder csv=new StringBuilder("Nucleus_ID,Voxel_Count,Volume_um3,Centroid_X_um,Centroid_Y_um,Centroid_Z_um,Touches_XY_Border,Touches_Z_Border,QC");
  if(shape)csv.append(",Equivalent_sphere_diameter_um,BBox_X_um,BBox_Y_um,BBox_Z_um,Ellipsoid_major_um,Ellipsoid_middle_um,Ellipsoid_minor_um,Major_minor_ratio");csv.append('\n');
  for(Stats t:all.values()) {
   double volume=t.n*s[0]*s[1]*s[2];csv.append(t.id+","+t.n+","+fmt(volume));for(int a=0;a<3;a++)csv.append(","+fmt(t.sums[a]/t.n));csv.append(","+t.xy+","+t.zb+","+((t.xy||t.zb)?"BORDER_OBSERVED_VOLUME":"OK"));
   if(shape){csv.append(","+fmt(Math.cbrt(6*volume/Math.PI)));for(int a=0;a<3;a++)csv.append(","+fmt((t.max[a]-t.min[a]+1)*s[a]));double[][] cov=new double[3][3];for(int a=0;a<3;a++)for(int b=0;b<3;b++)cov[a][b]=t.products[a][b]/t.n-t.sums[a]*t.sums[b]/(t.n*(double)t.n)+(a==b?s[a]*s[a]/12:0);double[] ev=eigenvalues(cov);for(int i=2;i>=0;i--)csv.append(","+fmt(2*Math.sqrt(5*Math.max(0,ev[i]))));csv.append(","+fmt(Math.sqrt(ev[2]/ev[0])));}
   csv.append('\n');
  }return csv.toString();
 }
 static double[] eigenvalues(double[][] a){for(int k=0;k<32;k++){int p=0,q=1;for(int i=0;i<3;i++)for(int j=i+1;j<3;j++)if(Math.abs(a[i][j])>Math.abs(a[p][q])){p=i;q=j;}if(Math.abs(a[p][q])<1e-14)break;double angle=.5*Math.atan2(2*a[p][q],a[q][q]-a[p][p]),c=Math.cos(angle),s=Math.sin(angle);double pp=a[p][p],qq=a[q][q],pq=a[p][q];a[p][p]=c*c*pp-2*s*c*pq+s*s*qq;a[q][q]=s*s*pp+2*s*c*pq+c*c*qq;a[p][q]=a[q][p]=0;for(int r=0;r<3;r++)if(r!=p&&r!=q){double rp=a[r][p],rq=a[r][q];a[r][p]=a[p][r]=c*rp-s*rq;a[r][q]=a[q][r]=s*rp+c*rq;}}double[] v={a[0][0],a[1][1],a[2][2]};Arrays.sort(v);return v;}
 static void saveUInt32(ImagePlus labels,double[] s,Path target)throws Exception {
  IMetadata metadata=MetadataTools.createOMEXMLMetadata();MetadataTools.populateMetadata(metadata,0,"NucRec3D nuclear instance labels",false,"XYZCT","uint32",labels.getWidth(),labels.getHeight(),labels.getStackSize(),1,1,1);
  metadata.setPixelsPhysicalSizeX(new Length(s[0],UNITS.MICROMETER),0);metadata.setPixelsPhysicalSizeY(new Length(s[1],UNITS.MICROMETER),0);metadata.setPixelsPhysicalSizeZ(new Length(s[2],UNITS.MICROMETER),0);
  OMETiffWriter writer=new OMETiffWriter();try{writer.setMetadataRetrieve(metadata);writer.setBigTiff(true);writer.setId(target.toString());for(int z=0;z<labels.getStackSize();z++){short[] a=(short[])labels.getStack().getPixels(z+1);byte[] b=new byte[a.length*4];for(int i=0;i<a.length;i++){int id=a[i]&65535;b[4*i]=(byte)(id>>>24);b[4*i+1]=(byte)(id>>>16);b[4*i+2]=(byte)(id>>>8);b[4*i+3]=(byte)id;}writer.saveBytes(z,b);}}finally{writer.close();}
 }
 static String saveProjection(ImagePlus labels,Path raw,double[] s,Path output)throws Exception {
  int w=labels.getWidth(),h=labels.getHeight(),nz=labels.getStackSize();int[] projection=new int[w*h];float[] rawMax=new float[w*h];boolean haveRaw=raw!=null&&Files.isRegularFile(raw);
  if(haveRaw){ImagePlus im=readImage(raw);try{if(im.getWidth()!=w||im.getHeight()!=h||im.getStackSize()!=nz||im.getNChannels()!=1||im.getNFrames()!=1)throw new IllegalArgumentException("Raw and labels shape mismatch");Arrays.fill(rawMax,Float.NEGATIVE_INFINITY);for(int z=1;z<=nz;z++){ij.process.ImageProcessor plane=im.getStack().getProcessor(z);for(int i=0;i<rawMax.length;i++)rawMax[i]=Math.max(rawMax[i],plane.getf(i));}}finally{im.close();}}
  // Foreground at the nearest occupied Z plane. Numeric ID maximum is not a projection intensity.
  for(int z=nz;z>=1;z--){short[] a=(short[])labels.getStack().getPixels(z);for(int i=0;i<a.length;i++)if(a[i]!=0)projection[i]=a[i]&65535;}
  float[] sorted=rawMax.clone();Arrays.sort(sorted);double low=sorted[(int)(.005*(sorted.length-1))],high=sorted[(int)(.998*(sorted.length-1))];
  int[] rgb=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++){int i=y*w+x,id=projection[i],g=haveRaw?(int)Math.max(0,Math.min(255,(rawMax[i]-low)*255/Math.max(1e-9,high-low))):0;boolean edge=id!=0&&(x==0||y==0||x==w-1||y==h-1||projection[i-1]!=id||projection[i+1]!=id||projection[i-w]!=id||projection[i+w]!=id);if(haveRaw)rgb[i]=edge?0x00ff80:(g<<16)|(g<<8)|g;else rgb[i]=id==0?0:java.awt.Color.HSBtoRGB((float)((id*.61803398875)%1),.8f,1f)&0xffffff;}
  java.awt.image.BufferedImage image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);image.setRGB(0,0,w,h,rgb,0,w);
  drawScaleBar(image,s);
  int[] colors=new int[w*h];for(int i=0;i<colors.length;i++){int id=projection[i];colors[i]=id==0?0:java.awt.Color.HSBtoRGB((float)((id*.61803398875)%1),.8f,1f)&0xffffff;}
  java.awt.image.BufferedImage maskImage=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);maskImage.setRGB(0,0,w,h,colors,0,w);drawScaleBar(maskImage,s);
  if(!javax.imageio.ImageIO.write(maskImage,"PNG",output.resolve("NucRec3D_Mask_Projection.png").toFile()))throw new IOException("Mask projection PNG writer unavailable");
  if(!javax.imageio.ImageIO.write(image,"PNG",output.resolve("NucRec3D_QC_Projection.png").toFile()))throw new IOException("PNG writer unavailable");return haveRaw?"raw maximum projection with nearest-Z occupied label silhouette outlines; overlaps are hidden":"nearest-Z occupied label color projection; raw image unavailable; overlaps are hidden";
 }
 static String fmt(double n){return String.format(Locale.ROOT,"%.9g",n);}
 static void write(Path p,String text)throws IOException{Files.write(p,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);}
 static Map<String,Object> map(Object... args){Map<String,Object> out=new LinkedHashMap<String,Object>();for(int i=0;i<args.length;i+=2)out.put((String)args[i],args[i+1]);return out;}
 static String sha(Path p)throws Exception {MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[1048576];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format("%02x",b&255));return s.toString();}
}
