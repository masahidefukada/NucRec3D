package sl3dfusion;
import ij.*;import ij.io.*;import ij.process.*;import ij.measure.Calibration;
import sl3dv2.SL3DNativeIO;import sl3dv2.SL3DNativeRepair;
import java.nio.file.*;import java.util.*;import java.util.regex.*;import java.security.*;
/** Fuse complementary masks using calibrated spatial support. */
public final class SL3DMultiscale {
 static String readText(Path p)throws Exception{return new String(Files.readAllBytes(p),java.nio.charset.StandardCharsets.UTF_8);}
 static void writeText(Path p,String s)throws Exception{Files.write(p,s.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 static Map<String,Object> map(Object... a){Map<String,Object> m=new LinkedHashMap<String,Object>();for(int i=0;i<a.length;i+=2)m.put(String.valueOf(a[i]),a[i+1]);return m;}
 static final float INF=Float.POSITIVE_INFINITY;
 static class Pairs {
  long[] keys=new long[2048];int[] vals=new int[2048];int size=0;
  int slot(long k){int i=(int)((k^(k>>>33))*0xff51afd7ed558ccdl)&(keys.length-1);while(keys[i]!=0&&keys[i]!=k)i=(i+1)&(keys.length-1);return i;}
  void add(long k,int v){if(k==0)throw new IllegalArgumentException();if(size*2>=keys.length){long[] old=keys;int[] ov=vals;keys=new long[old.length*2];vals=new int[keys.length];size=0;for(int i=0;i<old.length;i++)if(old[i]!=0)add(old[i],ov[i]);}int p=slot(k);if(keys[p]==0){keys[p]=k;size++;}vals[p]+=v;}
  int get(int l,int d){int i=slot(((long)l<<16)|d);return vals[i];}
 }
 static int[] counts(short[] a){int[] c=new int[65536];for(short v:a)c[v&65535]++;return c;}
 static final class Context {
  final int w,h,nz,n;final short[] fine,coarse,nearest;final float[] distance;final int[] fc,lc,zmin,zmax;final Pairs pairs=new Pairs();final long[] candidates;final double sx,sy,sz;
  Context(short[] f,short[] l,int w,int h,int nz,double sx,double sy,double sz,double maxRadius){
   if((long)w*h*nz!=f.length||f.length!=l.length)throw new IllegalArgumentException("Shape mismatch");
   for(double s:new double[]{sx,sy,sz,maxRadius})if(!(s>0)||!Double.isFinite(s))throw new IllegalArgumentException("Invalid physical scale/radius");
   this.w=w;this.h=h;this.nz=nz;this.n=f.length;this.sx=sx;this.sy=sy;this.sz=sz;fine=f;coarse=l;fc=counts(f);lc=counts(l);zmin=new int[65536];zmax=new int[65536];Arrays.fill(zmin,nz);Arrays.fill(zmax,-1);for(int i=0;i<n;i++)if(f[i]!=0){int id=f[i]&65535,z=i/(w*h);zmin[id]=Math.min(zmin[id],z);zmax[id]=Math.max(zmax[id],z);}
   for(int i=0;i<n;i++)if(f[i]!=0&&l[i]!=0)pairs.add(((long)(l[i]&65535)<<16)|(f[i]&65535),1);
   nearest=f.clone();distance=new float[n];for(int i=0;i<n;i++)distance[i]=f[i]==0?INF:0;
   edt(distance,nearest,w,h,nz,sx,sy,sz);
   int size=0;double rr=maxRadius*maxRadius;
   for(int i=0;i<n;i++)if(eligible(i,rr))size++;
   candidates=new long[size];int k=0;for(int i=0;i<n;i++)if(eligible(i,rr))candidates[k++]=((long)Float.floatToRawIntBits(distance[i])<<32)|(i&0xffffffffL);
   Arrays.sort(candidates);
  }
  boolean eligible(int i,double rr){int d=nearest[i]&65535,l=coarse[i]&65535;if(fine[i]!=0||d==0||l==0||distance[i]>rr)return false;int overlap=pairs.get(l,d);return overlap>=.25*fc[d]&&overlap>=.05*lc[l];}
 }
 /** Exact separable squared Euclidean distance with anisotropic physical sampling and nearest seed ID. */
 static void edt(float[] a,short[] labels,int w,int h,int nz,double sx,double sy,double sz){
  int m=Math.max(w,Math.max(h,nz));float[] f=new float[m],out=new float[m];short[] lab=new short[m],ol=new short[m];int[] v=new int[m];double[] t=new double[m+1];int wh=w*h;
  for(int axis=0;axis<3;axis++){
   int len=axis==0?w:axis==1?h:nz;double step=axis==0?sx:axis==1?sy:sz;int stride=axis==0?1:axis==1?w:wh;
   int lines=axis==0?h*nz:axis==1?w*nz:wh;
   for(int line=0;line<lines;line++){
    int base=axis==0?line*w:axis==1?(line/w)*wh+line%w:line;
    for(int q=0;q<len;q++){f[q]=a[base+q*stride];lab[q]=labels[base+q*stride];}
    edtLine(f,lab,out,ol,len,step*step,v,t);
    for(int q=0;q<len;q++){a[base+q*stride]=out[q];labels[base+q*stride]=ol[q];}
   }
  }
 }
 static void edtLine(float[] f,short[] labels,float[] out,short[] ol,int n,double s2,int[] v,double[] t){
  int k=-1;
  for(int q=0;q<n;q++){
   if(!Float.isFinite(f[q]))continue;double intersection=Double.NEGATIVE_INFINITY;
   while(k>=0){int p=v[k];intersection=((double)f[q]-f[p]+s2*((double)q*q-(double)p*p))/(2*s2*(q-p));if(intersection>t[k])break;k--;}
   k++;v[k]=q;t[k]=k==0?Double.NEGATIVE_INFINITY:intersection;t[k+1]=Double.POSITIVE_INFINITY;
  }
  if(k<0){Arrays.fill(out,0,n,INF);Arrays.fill(ol,0,n,(short)0);return;}
  int j=0;for(int q=0;q<n;q++){while(j<k&&t[j+1]<q)j++;int p=v[j];out[q]=(float)(f[p]+s2*(q-p)*(q-p));ol[q]=labels[p];}
 }
 static class Result {short[] labels;Map<String,Object> audit;Result(short[] l,Map<String,Object> a){labels=l;audit=a;}}
 static Result fuse(Context c,double radius,double maxIncrease,boolean novel){return fuse(c,radius,maxIncrease,novel,Double.POSITIVE_INFINITY);}
 static Result fuse(Context c,double radius,double maxIncrease,boolean novel,double zMargin){
  if(Double.isNaN(zMargin)||zMargin<0)throw new IllegalArgumentException("Invalid Z margin");
  if(radius<=0||maxIncrease<0||!Double.isFinite(radius)||!Double.isFinite(maxIncrease))throw new IllegalArgumentException("Invalid fusion limits");
  short[] out=c.fine.clone();int[] added=new int[65536];int proposed=0;double rr=radius*radius;
  for(long key:c.candidates){int i=(int)key;if(c.distance[i]>rr)break;int d=c.nearest[i]&65535;int z=i/(c.w*c.h);if(z*c.sz<c.zmin[d]*c.sz-zMargin||z*c.sz>c.zmax[d]*c.sz+zMargin)continue;if(added[d]<(long)Math.floor(c.fc[d]*maxIncrease)){out[i]=(short)d;added[d]++;proposed++;}}
  // Keep only additions connected to an original fine voxel of the same ID.
  boolean[] seen=new boolean[c.n];int[] queue=new int[c.n];int head=0,tail=0,wh=c.w*c.h;
  for(int i=0;i<c.n;i++)if(c.fine[i]!=0){seen[i]=true;queue[tail++]=i;}
  while(head<tail){int i=queue[head++],x=i%c.w,y=(i/c.w)%c.h,z=i/wh;short id=out[i];
   if(x>0)tail=visit(i-1,id,out,seen,queue,tail);if(x+1<c.w)tail=visit(i+1,id,out,seen,queue,tail);
   if(y>0)tail=visit(i-c.w,id,out,seen,queue,tail);if(y+1<c.h)tail=visit(i+c.w,id,out,seen,queue,tail);
   if(z>0)tail=visit(i-wh,id,out,seen,queue,tail);if(z+1<c.nz)tail=visit(i+wh,id,out,seen,queue,tail);
  }
  int kept=0;for(int i=0;i<c.n;i++)if(c.fine[i]==0&&out[i]!=0){if(!seen[i])out[i]=0;else kept++;}
  int max=0;for(int d=1;d<c.fc.length;d++)if(c.fc[d]>0)max=d;int[] novelIDs=new int[65536];int novelCount=0,novelVoxels=0;
  if(novel){int[] overlap=new int[65536];for(int i=0;i<c.n;i++)if(c.coarse[i]!=0&&c.fine[i]!=0)overlap[c.coarse[i]&65535]++;
   for(int l=1;l<c.lc.length;l++)if(c.lc[l]>0&&overlap[l]<=.05*c.lc[l]){if(max==65535)throw new IllegalStateException("uint16 ID capacity exceeded");novelIDs[l]=++max;novelCount++;}
   for(int i=0;i<c.n;i++)if(out[i]==0&&novelIDs[c.coarse[i]&65535]>0){out[i]=(short)novelIDs[c.coarse[i]&65535];novelVoxels++;}
  }
  int changed=0;for(int i=0;i<c.n;i++){if(c.fine[i]!=0&&out[i]!=c.fine[i])throw new AssertionError("Anchor changed");if(out[i]!=c.fine[i])changed++;}
  return new Result(out,map("engine","SL3D_MULTISCALE_BOUNDED_V2","anchor","fine-grid D01","support","coarse-grid L01","radius_um",radius,"Z_margin_um",Double.isFinite(zMargin)?zMargin:"unlimited","max_added_fraction_of_anchor",maxIncrease,"minimum_intersection_fraction_of_fine",.25,"minimum_intersection_fraction_of_coarse",.05,"add_novel_coarse_objects",novel,"novel_max_anchor_overlap_fraction",.05,"candidate_voxels",c.candidates.length,"growth_proposed",proposed,"growth_kept",kept,"growth_disconnected_removed",proposed-kept,"novel_coarse_objects",novelCount,"novel_voxels",novelVoxels,"changed_voxels",changed,"original_anchor_voxels_unchanged",true,"distance","3D Euclidean in um; exact separable squared EDT with float storage","added_connectivity","6-neighbor same-ID connection to an original anchor voxel","XY_border_policy","Keep","Z_border_policy","Keep","GT_used_for_fusion",false));
 }
 static Result gated(Context c,double radius,double maxIncrease,boolean novel,double zMargin,double tolerance){
  if(!Double.isFinite(tolerance)||tolerance<0)throw new IllegalArgumentException("Invalid volume agreement tolerance");
  long nf=c.n-c.fc[0],nl=c.n-c.lc[0];double ratio=nf==0?(nl==0?1:Double.POSITIVE_INFINITY):nl/(double)nf;boolean agreement=ratio>=1/(1+tolerance)&&ratio<=1+tolerance;
  Result r=fuse(c,radius,agreement?maxIncrease:0,agreement&&novel,zMargin);r.audit.put("engine","SL3D_MULTISCALE_BOUNDED_V3");r.audit.put("requested_max_added_fraction",maxIncrease);r.audit.put("global_support_anchor_volume_ratio",Double.isFinite(ratio)?ratio:"infinite");r.audit.put("volume_agreement_tolerance",tolerance);r.audit.put("volume_agreement_passed",agreement);r.audit.put("fallback_to_original_fine_labels",!agreement);return r;
 }
 static int visit(int p,short id,short[] out,boolean[] seen,int[] q,int tail){if(!seen[p]&&out[p]==id){seen[p]=true;q[tail++]=p;}return tail;}
 static short[] read(ImagePlus im){if(im==null||im.getBitDepth()!=16||im.getNChannels()!=1||im.getNFrames()!=1)throw new IllegalArgumentException("Single-channel uint16 stack required");int n=Math.toIntExact((long)im.getWidth()*im.getHeight()*im.getStackSize());short[] a=new short[n];int plane=im.getWidth()*im.getHeight();for(int z=0;z<im.getStackSize();z++)System.arraycopy(im.getStack().getPixels(z+1),0,a,z*plane,plane);return a;}
 static double[] scale(String path)throws Exception{String s=readText(Paths.get(path).getParent().resolve("SL3D_Napari_Display.json"));Matcher m=Pattern.compile("\\\"primary_scale_um_zyx\\\"\\s*:\\s*\\[([^]]+)\\]").matcher(s);if(!m.find())throw new IllegalArgumentException("SL3D scale JSON required");String[] a=m.group(1).split(",");if(a.length!=3)throw new IllegalArgumentException("Scale shape");double[] out=new double[3];for(int i=0;i<3;i++){out[i]=Double.parseDouble(a[i].trim());if(!(out[i]>0)||!Double.isFinite(out[i]))throw new IllegalArgumentException("Invalid scale");}return out;}
 static String sha(Path p)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");try(java.io.InputStream in=Files.newInputStream(p)){byte[] b=new byte[1048576];int n;while((n=in.read(b))>0)d.update(b,0,n);}StringBuilder hex=new StringBuilder();for(byte v:d.digest())hex.append(String.format(Locale.ROOT,"%02x",v&255));return hex.toString();}
 static void export(Context c,Result r,String fine,String coarse,String folder)throws Exception{
  Path dir=Paths.get(folder);if(Files.exists(dir))throw new IllegalStateException("Output already exists: "+dir);Files.createDirectories(dir);ImageStack st=new ImageStack(c.w,c.h);int wh=c.w*c.h;
  for(int z=0;z<c.nz;z++)st.addSlice(new ShortProcessor(c.w,c.h,Arrays.copyOfRange(r.labels,z*wh,(z+1)*wh),null));ImagePlus im=new ImagePlus("SL3D_Multiscale",st);Calibration cal=im.getCalibration();cal.pixelWidth=c.sx;cal.pixelHeight=c.sy;cal.pixelDepth=c.sz;cal.setUnit("um");SL3DNativeIO.save(im,folder);im.close();
  String metadata=readText(dir.resolve("SL3D_Napari_Display.json")).replace("\"version\":\"2.1.0\"","\"version\":\"EXP-FUSION-0.3\",\"parent_IO_version\":\"2.1.0\"");writeText(dir.resolve("SL3D_Napari_Display.json"),metadata);
  int[] count=counts(r.labels),slices=new int[65536];long[] xx=new long[65536],yy=new long[65536],zz=new long[65536];boolean[] xy=new boolean[65536],ze=new boolean[65536];
  for(int z=0;z<c.nz;z++){boolean[] hit=new boolean[65536];for(int y=0;y<c.h;y++)for(int x=0;x<c.w;x++){int id=r.labels[z*wh+y*c.w+x]&65535;if(id==0)continue;xx[id]+=x;yy[id]+=y;zz[id]+=z;hit[id]=true;xy[id]|=x==0||y==0||x==c.w-1||y==c.h-1;ze[id]|=z==0||z==c.nz-1;}for(int id=1;id<65536;id++)if(hit[id])slices[id]++;}
  StringBuilder csv=new StringBuilder("Nucleus_ID,Voxel_Count,Volume_um3,Centroid_Z_px,Centroid_Y_px,Centroid_X_px,Centroid_Z_um,Centroid_Y_um,Centroid_X_um,Z_Slices,Touches_XY_Border,Touches_Z_Border,QC\n");for(int id=1;id<65536;id++)if(count[id]>0){double z=zz[id]/(double)count[id],y=yy[id]/(double)count[id],x=xx[id]/(double)count[id];csv.append(String.format(Locale.ROOT,"%d,%d,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%d,%d,%d,EXPERIMENTAL_MULTISCALE\n",id,count[id],count[id]*c.sx*c.sy*c.sz,z,y,x,z*c.sz,y*c.sy,x*c.sx,slices[id],xy[id]?1:0,ze[id]?1:0));}writeText(dir.resolve("SL3D_Nuclei.csv"),csv.toString());
  r.audit.put("fine_labels",fine);r.audit.put("coarse_labels",coarse);r.audit.put("fine_sha256",sha(Paths.get(fine)));r.audit.put("coarse_sha256",sha(Paths.get(coarse)));writeText(dir.resolve("SL3D_Fusion_Review.json"),SL3DNativeRepair.json(r.audit)+"\n");writeText(dir.resolve("COMPLETE.txt"),"SL3D experimental multiscale fusion complete\n");
 }
 static String setting(String path,String key)throws Exception{String text=readText(Paths.get(path).getParent().resolve("SL3D_Settings.txt"));for(String line:text.split("\\r?\\n"))if(line.startsWith(key))return line.substring(key.length()).trim();throw new IllegalArgumentException("Source identity missing: "+key);}
 public static String run(String fine,String coarse,String folder,String options)throws Exception{main(new String[]{fine,coarse,folder,options});return folder;}
 public static void main(String[] args)throws Exception{
  if(args.length<4||(args.length-2)%2!=0)throw new IllegalArgumentException("fine.tif coarse.tif output options[radius,cap,novel] ...");ImagePlus fi=new Opener().openImage(args[0]),li=new Opener().openImage(args[1]);short[] f=read(fi),l=read(li);if(fi.getWidth()!=li.getWidth()||fi.getHeight()!=li.getHeight()||fi.getStackSize()!=li.getStackSize())throw new IllegalArgumentException("Shape mismatch");for(String key:new String[]{"Input=","Nucleus_channel="}){
 String a=setting(args[0],key),b=setting(args[1],key);if(!a.equals(b))throw new IllegalArgumentException("Different source image/channel: "+key);
 }double[] scale=scale(args[0]),ls=scale(args[1]);for(int i=0;i<3;i++)if(Math.abs(scale[i]-ls[i])>1e-9*Math.max(scale[i],ls[i]))throw new IllegalArgumentException("Calibration mismatch");
  double maxRadius=0;for(int i=3;i<args.length;i+=2)maxRadius=Math.max(maxRadius,Double.parseDouble(args[i].split(",")[0]));Context c=new Context(f,l,fi.getWidth(),fi.getHeight(),fi.getStackSize(),scale[2],scale[1],scale[0],maxRadius);fi.close();li.close();
  for(int i=2;i<args.length;i+=2){String[] opts=args[i+1].split(",");double radius=Double.parseDouble(opts[0]),cap=Double.parseDouble(opts[1]);boolean novel=Boolean.parseBoolean(opts[2]);double zMargin=opts.length>3?Double.parseDouble(opts[3]):Double.POSITIVE_INFINITY;Result result=opts.length>4?gated(c,radius,cap,novel,zMargin,Double.parseDouble(opts[4])):fuse(c,radius,cap,novel,zMargin);export(c,result,args[0],args[1],args[i]);System.out.println(args[i]+": "+SL3DNativeRepair.json(result.audit));}
 }
}
