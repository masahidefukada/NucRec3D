import ij.*;
import ij.plugin.PlugIn;
import ij.process.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import org.scijava.Context;
import net.imagej.ops.OpService;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.type.numeric.real.FloatType;
import de.csbdresden.csbdeep.normalize.HistogramPercentile;
import de.csbdresden.stardist.Candidates;

/** Fiji preprocessing and StarDist Java NMS; Python TensorFlow inference only. */
public class Python_StarDist_Bridge implements PlugIn {
 static Process worker;
 static BufferedWriter requests;
 static BufferedReader replies;
 static Context context;
 static Path runtime=Paths.get(System.getProperty("user.home"),"Library","Application Support","FijiStarDistPython");
 static Gson gson=new Gson();
 public void run(String arg) {
  try {
   if("stop".equals(arg)){stop();return;}
   String options=Macro.getOptions(); if(options==null)options=arg;
   double prob=Double.parseDouble(Macro.getValue(options,"prob","0.75"));
   double nms=Double.parseDouble(Macro.getValue(options,"nms","0.30"));
   int border=Integer.parseInt(Macro.getValue(options,"border","2"));
   ImagePlus result=predict(IJ.getImage(),prob,nms,border);
   result.show();
  } catch(Exception e){IJ.handleException(e);throw new RuntimeException("Python StarDist failed: "+e,e);}
 }
 static synchronized void start() throws Exception {
  if(worker!=null&&worker.isAlive())return;
  Properties cfg=new Properties();try(Reader r=Files.newBufferedReader(runtime.resolve("bridge.properties"))){cfg.load(r);}
  Files.createDirectories(runtime.resolve("cache"));
  ProcessBuilder pb=new ProcessBuilder(cfg.getProperty("python"),"-u",runtime.resolve("worker.py").toString());
  pb.environment().put("MPLCONFIGDIR",runtime.resolve("cache").toString());
  pb.redirectError(ProcessBuilder.Redirect.appendTo(runtime.resolve("worker.log").toFile()));
  worker=pb.start();requests=new BufferedWriter(new OutputStreamWriter(worker.getOutputStream(),"UTF-8"));
  replies=new BufferedReader(new InputStreamReader(worker.getInputStream(),"UTF-8"));
  Runtime.getRuntime().addShutdownHook(new Thread(()->{if(worker!=null)worker.destroy();}));
 }
 public static synchronized void stop(){if(worker!=null){worker.destroy();worker=null;}}
 static float[] readFloats(Path path,int n)throws Exception {
  byte[] bytes=Files.readAllBytes(path);if(bytes.length!=n*4)throw new IOException("Invalid tensor length");
  float[] a=new float[n];ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(a);return a;
 }
 public static synchronized ImagePlus predict(ImagePlus src,double threshold,double nms,int border)throws Exception {
  if(src.getStackSize()!=1)throw new IllegalArgumentException("Bridge requires a single preprocessed XY slice");
  if(!(threshold>0&&threshold<1&&nms>=0&&nms<=1&&border>=0))throw new IllegalArgumentException("Invalid detection parameters");
  int w=src.getWidth(),h=src.getHeight();
  float[] input=(float[])src.getProcessor().convertToFloatProcessor().getPixelsCopy();
  if(context==null)context=new Context(OpService.class);
  float[] levels=new HistogramPercentile<FloatType>().computePercentiles(ArrayImgs.floats(input,w,h),new float[]{0.5f,99.8f},context.service(OpService.class));
  float factor=levels[1]-levels[0]>=1e-7?1f/(levels[1]-levels[0]):1f;
  for(int i=0;i<input.length;i++)input[i]=Math.max(0f,(input[i]-levels[0])*factor);
  Path temp=Files.createTempDirectory("fiji-stardist-");
  try {
   Path in=temp.resolve("input.f32"),prefix=temp.resolve("prediction");
   ByteBuffer buf=ByteBuffer.allocate(input.length*4).order(ByteOrder.LITTLE_ENDIAN);buf.asFloatBuffer().put(input);Files.write(in,buf.array());
   start();JsonObject req=new JsonObject();req.addProperty("input",in.toString());req.addProperty("prefix",prefix.toString());req.addProperty("width",w);req.addProperty("height",h);
   requests.write(gson.toJson(req));requests.newLine();requests.flush();
   long deadline=System.currentTimeMillis()+600000;
   while(!replies.ready()) {
    if(!worker.isAlive())throw new IOException("Python worker exited. See "+runtime.resolve("worker.log"));
    if(IJ.escapePressed()||System.currentTimeMillis()>deadline){stop();throw new IOException("Python inference cancelled or timed out");}
    Thread.sleep(50);
   }
   String line=replies.readLine();JsonObject res=gson.fromJson(line,JsonObject.class);
   if(!res.get("ok").getAsBoolean())throw new IOException(res.get("error").getAsString());
   int dw=res.get("width").getAsInt(),dh=res.get("height").getAsInt(),rays=res.get("rays").getAsInt(),gx=res.get("grid_x").getAsInt(),gy=res.get("grid_y").getAsInt();
   float[] smallP=readFloats(Paths.get(prefix+".prob"),dw*dh),smallD=readFloats(Paths.get(prefix+".dist"),dw*dh*rays);
   // Same sparse probability upsampling / nearest distance upsampling as export_TF.
   float[] prob=new float[w*h],dist=new float[w*h*rays];
   for(int y=0;y<h;y++)for(int x=0;x<w;x++){
    int q=(y/gy)*dw+x/gx,p=y*w+x;
    if(y%gy==0&&x%gx==0)prob[p]=smallP[q];
    for(int r=0;r<rays;r++)dist[r*w*h+p]=smallD[r*dw*dh+q];
   }
   Candidates candidates=new Candidates(ArrayImgs.floats(prob,w,h),ArrayImgs.floats(dist,w,h,rays),threshold,border,null);
   candidates.nms(nms);
   if(candidates.getWinner().size()>65535)throw new IOException("Too many labels");
   ShortProcessor labels=new ShortProcessor(w,h);int label=candidates.getWinner().size()+1;
   for(int i=candidates.getWinner().size()-1;i>=0;i--){labels.setColor(i+1);labels.fill(candidates.getPolygonRoi(candidates.getWinner().get(i)));}
   ImagePlus out=new ImagePlus("Label Image",labels);out.setCalibration(src.getCalibration().copy());
   IJ.log("Python StarDist: "+(label-1)+" nuclei; "+line);
   return out;
  } finally {try(java.util.stream.Stream<Path> files=Files.walk(temp)){files.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(IOException e){}});}}
 }
}
