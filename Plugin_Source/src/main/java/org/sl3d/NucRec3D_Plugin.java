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

/** Fiji front end; segmentation stays the frozen NucRec3D v2.6.1 engine. */
public final class NucRec3D_Plugin implements PlugIn {
 public static final String VERSION="2.6.1", ENGINE="2.6.1";
 private static final AtomicBoolean BUSY=new AtomicBoolean();
 private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().serializeSpecialFloatingPointValues().create();
 public static final class Options {
  public boolean summary=true,nuclei=true,png=true,labels=true,uint32=false,shape=false;
 }
 @Override public void run(String argument) {
  if(!BUSY.compareAndSet(false,true)){IJ.error("NucRec3D","An NucRec3D task is already running.");return;}
  try {
   GenericDialog d=createDialog();d.showDialog();if(d.wasCanceled())return;
   boolean exportOnly=d.getNextChoiceIndex()==1;
   Path input=Paths.get(d.getNextString()),output=Paths.get(d.getNextString());
   String backend=d.getNextChoice();
   Options o=new Options();o.summary=d.getNextBoolean();o.nuclei=d.getNextBoolean();o.png=d.getNextBoolean();o.labels=d.getNextBoolean();o.uint32=d.getNextBoolean();o.shape=d.getNextBoolean();
   if(!(o.summary||o.nuclei||o.png||o.labels||o.uint32||o.shape))throw new IllegalArgumentException("Select at least one output.");
   if(exportOnly&&!input.getFileName().toString().equals("SL3D_Labels.tif"))throw new IllegalArgumentException("Select the primary SL3D_Labels.tif file.");
   if(!Files.isRegularFile(input))throw new IllegalArgumentException("Select an input file.");
   if(!Files.isDirectory(output))throw new IllegalArgumentException("Select an existing output parent folder.");
   if(!exportOnly) {
    // The frozen macros close windows and reset ROI Manager. Fail before any mutation.
    if(WindowManager.getImageCount()>0)throw new IllegalArgumentException("Save and close open image windows before segmentation. Read images from disk; save and close existing images first.");
    RoiManager rm=RoiManager.getInstance();if(rm!=null&&rm.getCount()>0)throw new IllegalArgumentException("Save and clear ROI Manager before segmentation.");
    preflight(input,backend.equals("Native Fiji")?"Windows":"MacPython");
   }
   Path run=Files.createTempDirectory(output,"NucRec3D_");
   write(run.resolve("STARTED.json"),JSON.toJson(map("plugin_version",VERSION,"input",input.toAbsolutePath().toString(),"started_utc",java.time.Instant.now().toString())));
   try {
    Path result=input.getParent();
    if(!exportOnly) {
     Path engine=extractEngine(backend.equals("Native Fiji")?"Windows":"MacPython",run.resolve("engine"));
     Path work=Files.createDirectory(run.resolve("work"));result=runPipeline(engine,input,work,"","");
    }
    Path exports=Files.createDirectory(run.resolve("outputs"));
    exportResult(result,exportOnly?null:input,exports,o);
    write(run.resolve("COMPLETE.txt"),"NucRec3D plugin "+VERSION+" complete\nOutputs="+exports+"\n");
    IJ.log("NucRec3D complete: "+exports);IJ.showMessage("NucRec3D complete","Outputs saved to:\n"+exports);
   } catch(Exception e){write(run.resolve("FAILED.txt"),e.toString()+"\n");throw e;}
  } catch(Exception e){IJ.handleException(e);}finally{BUSY.set(false);IJ.showStatus("NucRec3D finished");}
 }
 public static GenericDialog createDialog() {
  GenericDialog d=new GenericDialog("NucRec3D "+VERSION+" — 3D nuclear quantification");
  d.addMessage("Segmentation engine: NucRec3D v2.6.1 (fixed conditions). XY and Z edges are retained.\nInput: one nuclear channel, one series, one timepoint, calibrated Z stack.\nFor segmentation, save/close image windows and clear ROI Manager first.");
  d.addChoice("Task",new String[]{"Segment nuclear image","Export existing NucRec3D result"},"Segment nuclear image");
  d.addFileField("Input image / existing SL3D_Labels.tif","");
  d.addDirectoryField("Output parent folder","");
  d.addChoice("Detection backend",new String[]{"Native Fiji","Mac Python StarDist Bridge"},IJ.isMacOSX()?"Mac Python StarDist Bridge":"Native Fiji");
  d.addCheckbox("Image summary CSV",true);d.addCheckbox("Per-nucleus measurements CSV",true);
  d.addCheckbox("QC projection PNG",true);d.addCheckbox("3D labels TIFF (uint16)",true);
  d.addCheckbox("3D labels OME-TIFF (uint32; optional)",false);
  d.addCheckbox("Detailed morphology CSV",false);
  d.addMessage("Mac: the installed StarDist Python Bridge is used only for detection.\nExisting-result export runs entirely in Fiji. Settings/provenance are always saved.\nVolumes describe the observed stack; sectioned nuclei can be incomplete.");return d;
 }
 static void preflight(Path input,String backend)throws Exception {
  if(backend.equals("MacPython"))Class.forName("Python_StarDist_Bridge",false,IJ.getClassLoader());
  else Class.forName("de.csbdresden.stardist.StarDist2D",false,IJ.getClassLoader());
  ImageReader reader=new ImageReader();try{reader.setId(input.toString());if(reader.getSeriesCount()!=1||reader.getSizeC()!=1||reader.getSizeT()!=1||reader.getSizeZ()<2||reader.isRGB())throw new IllegalArgumentException("Export one nuclear channel / one series / one timepoint as a calibrated Z stack first.");}finally{reader.close();}
  // Read calibration before opening the work folder or invoking detection.
  ImagePlus im=readImage(input);try{scale(im,null);}finally{im.close();}
 }
 public static Path extractEngine(String platform,Path root)throws Exception {
  if(!platform.equals("Windows")&&!platform.equals("MacPython"))throw new IllegalArgumentException("Unknown backend");
  String prefix="/engines/"+platform+"/";
  Properties list=new Properties();try(InputStream in=NucRec3D_Plugin.class.getResourceAsStream(prefix+"resources.properties")){if(in==null)throw new IOException("Bundled engine missing");list.load(in);}
  for(String name:list.stringPropertyNames()) {
   Path dest=root.resolve(name).normalize();if(!dest.startsWith(root))throw new IOException("Invalid bundled resource");
   Files.createDirectories(dest.getParent());try(InputStream in=NucRec3D_Plugin.class.getResourceAsStream(prefix+name)){if(in==null)throw new IOException("Resource missing: "+name);Files.copy(in,dest);}
   if(!sha(dest).equals(list.getProperty(name)))throw new IOException("Engine checksum mismatch: "+name);
  }
  return root.toAbsolutePath();
 }
 public static Path runPipeline(Path root,Path input,Path work,String fine,String coarse)throws Exception {
  System.clearProperty("sl3d.pipeline.result");
  String js=new String(Files.readAllBytes(root.resolve("support/pipeline.js")),StandardCharsets.UTF_8)+"\nsl3dPipelineRun("+JSON.toJson(root.toString()+File.separator)+","+JSON.toJson(input.toAbsolutePath().toString())+","+JSON.toJson(work.toAbsolutePath().toString())+","+JSON.toJson(fine)+","+JSON.toJson(coarse)+");";
  String result=IJ.runMacro("eval(\"script\","+JSON.toJson(js)+");");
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
 public static Map<String,Object> exportResult(Path result,Path raw,Path output,Options options)throws Exception {
  if(!Files.isDirectory(output))throw new IllegalArgumentException("Output directory required");
  try(java.util.stream.Stream<Path> children=Files.list(output)){if(children.findAny().isPresent())throw new IllegalArgumentException("Export folder must be empty");}
  Path source=result.resolve("SL3D_Labels.tif");if(!Files.isRegularFile(source))throw new IOException("Select SL3D_Labels.tif in an existing result folder");
  ImagePlus labels=IJ.openImage(source.toString());if(labels==null)throw new IOException("Cannot read labels");
  try {
   if(labels.getBitDepth()!=16||labels.getNChannels()!=1||labels.getNFrames()!=1)throw new IllegalArgumentException("Existing NucRec3D uint16 single-channel labels required");
   double[] s=scale(labels,result.resolve("SL3D_Napari_Display.json"));calibrate(labels,s);
   int w=labels.getWidth(),h=labels.getHeight(),nz=labels.getStackSize();
   TreeMap<Integer,Stats> nuclei=new TreeMap<Integer,Stats>();
   for(int z=0;z<nz;z++){short[] pixels=(short[])labels.getStack().getPixels(z+1);for(int y=0;y<h;y++)for(int x=0;x<w;x++) {
    int id=pixels[y*w+x]&65535;if(id==0)continue;Stats t=nuclei.get(id);if(t==null){t=new Stats(id);nuclei.put(id,t);}t.add(x,y,z,w,h,nz,s);
   }}
   if(options.nuclei)write(output.resolve("SL3D_Nuclei.csv"),measurements(nuclei,s,false));
   if(options.shape)write(output.resolve("SL3D_Morphology.csv"),measurements(nuclei,s,true));
   List<Double> volumes=new ArrayList<Double>();double sum=0;int xy=0,zb=0;for(Stats t:nuclei.values()){double v=t.n*s[0]*s[1]*s[2];sum+=v;volumes.add(v);if(t.xy)xy++;if(t.zb)zb++;}Collections.sort(volumes);int n=volumes.size();
   if(options.summary)write(output.resolve("SL3D_Summary.csv"),"Nuclei_count,Mean_observed_volume_um3,Median_observed_volume_um3,Total_observed_volume_um3,Touches_XY_count,Touches_Z_count,X_um,Y_um,Z_um,Image_X_pixels,Image_Y_pixels,Image_Z_slices\n"+n+","+(n==0?"":fmt(sum/n))+","+(n==0?"":fmt(n%2==1?volumes.get(n/2):(volumes.get(n/2-1)+volumes.get(n/2))/2))+","+fmt(sum)+","+xy+","+zb+","+fmt(s[0])+","+fmt(s[1])+","+fmt(s[2])+","+w+","+h+","+nz+"\n");
   if(options.labels)Files.copy(source,output.resolve("SL3D_Labels.tif")); // Preserve validated engine pixels/IDs; avoid a second ImageJ TIFF save.
   if(options.uint32)saveUInt32(labels,s,output.resolve("SL3D_Labels_uint32.ome.tif"));
   String preview=options.png?saveProjection(labels,raw,s,output):"disabled";
   String sourceEngine="unknown";if(Files.isRegularFile(result.resolve("SL3D_Settings.txt")))for(String line:Files.readAllLines(result.resolve("SL3D_Settings.txt"),StandardCharsets.UTF_8))if(line.startsWith("Macro_version="))sourceEngine=line.substring(14);else if(line.startsWith("SL3D_version="))sourceEngine=line.substring(13);
   Map<String,Object> provenance=map("plugin_version",VERSION,"segmentation_engine",sourceEngine,"source_result",result.toAbsolutePath().toString(),"source_labels_sha256",sha(source),"nuclei_count",n,"options",options,"axes","ZYX","scale_um_zyx",new double[]{s[2],s[1],s[0]},"centroid_origin","zero-based voxel centers; no stage-coordinate offset","XY_border_policy","Keep","Z_border_policy","Keep","volume_definition","observed within imaged stack; truncated nuclei are retained","detailed_shape_definition","equivalent-sphere diameter, occupied bounding box lengths, covariance equivalent-ellipsoid axes including voxel second moments; no surface-area/sphericity estimate","preview",preview,"created_utc",java.time.Instant.now().toString());
   if(raw!=null)provenance.put("raw_input",map("path",raw.toAbsolutePath().toString(),"sha256",sha(raw)));
   write(output.resolve("SL3D_Calibration.json"),JSON.toJson(map("version",VERSION,"axes","ZYX","unit","um","scale_um_zyx",new double[]{s[2],s[1],s[0]},"shape_zyx",new int[]{nz,h,w},"labels",options.labels?"SL3D_Labels.tif":null,"dtype","uint16","XY_border_policy","Keep","Z_border_policy","Keep"))+"\n");
   if(Files.isRegularFile(result.resolve("SL3D_Nuclei.csv")))Files.copy(result.resolve("SL3D_Nuclei.csv"),output.resolve("SL3D_Engine_Nuclei.csv"));
   for(String name:new String[]{"SL3D_Settings.txt","SL3D_Object_Review.json","SL3D_Joint_Review.json"})if(Files.isRegularFile(result.resolve(name)))Files.copy(result.resolve(name),output.resolve(name));
   Path bundled=output.getParent().resolve("engine/FILE_SHA256.json");if(Files.isRegularFile(bundled))Files.copy(bundled,output.resolve("Engine_FILE_SHA256.json"));
   write(output.resolve("SL3D_Run.json"),JSON.toJson(provenance)+"\n");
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
  java.awt.Graphics2D g=image.createGraphics();try{g.setColor(java.awt.Color.WHITE);g.setFont(new java.awt.Font("SansSerif",java.awt.Font.PLAIN,Math.max(10,w/90)));double desired=w*s[0]*.15,power=Math.pow(10,Math.floor(Math.log10(desired))),bar=Math.floor(desired/power)*power;int pixels=Math.max(1,(int)Math.round(bar/s[0])),margin=Math.max(4,w/60),yy=h-margin-6;if(pixels+2*margin<w&&yy>20){g.fillRect(margin,yy,pixels,Math.max(2,h/200));g.drawString(fmt(bar)+" um",margin,yy-4);}}finally{g.dispose();}
  if(!javax.imageio.ImageIO.write(image,"PNG",output.resolve("SL3D_QC_Projection.png").toFile()))throw new IOException("PNG writer unavailable");return haveRaw?"raw maximum projection with nearest-Z occupied label silhouette outlines; overlaps are hidden":"nearest-Z occupied label color projection; raw image unavailable; overlaps are hidden";
 }
 static String fmt(double n){return String.format(Locale.ROOT,"%.9g",n);}
 static void write(Path p,String text)throws IOException{Files.write(p,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);}
 static Map<String,Object> map(Object... args){Map<String,Object> out=new LinkedHashMap<String,Object>();for(int i=0;i<args.length;i+=2)out.put((String)args[i],args[i+1]);return out;}
 static String sha(Path p)throws Exception {MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[1048576];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format("%02x",b&255));return s.toString();}
}
