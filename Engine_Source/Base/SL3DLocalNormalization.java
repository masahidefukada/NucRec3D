package sl3dv2;
import ij.ImagePlus;
import ij.ImageStack;
import ij.io.FileSaver;
import ij.process.FloatProcessor;
import java.util.Arrays;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Spatial percentile normalization of a COPY, with a shared XY map for all Z. */
public final class SL3DLocalNormalization {
    private static double quantile(float[] a,double q){
        double t=(a.length-1)*q;int i=(int)t;return a[i]+(a[Math.min(i+1,a.length-1)]-a[i])*(t-i);
    }
    private static int reflect(int x,int n){while(x<0||x>=n)x=x<0?-x-1:2*n-x-1;return x;}
    private static double[] smooth(double[] a,int nx,int ny){
        double[] b=new double[a.length],c=new double[a.length];double[] k=new double[9];double sum=0;
        for(int i=-4;i<=4;i++){k[i+4]=Math.exp(-i*i/2.);sum+=k[i+4];}
        for(int i=0;i<9;i++)k[i]/=sum;
        for(int y=0;y<ny;y++)for(int x=0;x<nx;x++)for(int d=-4;d<=4;d++)b[y*nx+x]+=a[y*nx+reflect(x+d,nx)]*k[d+4];
        for(int y=0;y<ny;y++)for(int x=0;x<nx;x++)for(int d=-4;d<=4;d++)c[y*nx+x]+=b[reflect(y+d,ny)*nx+x]*k[d+4];
        return c;
    }
    private static double[] resize(double[] a,int nx,int ny,int w,int h){
        double[] out=new double[w*h];
        for(int y=0;y<h;y++){
            double fy=Math.max(0,Math.min(ny-1,(y+.5)*ny/h-.5));int y0=(int)fy,y1=Math.min(ny-1,y0+1);fy-=y0;
            for(int x=0;x<w;x++){
                double fx=Math.max(0,Math.min(nx-1,(x+.5)*nx/w-.5));int x0=(int)fx,x1=Math.min(nx-1,x0+1);fx-=x0;
                out[y*w+x]=(1-fy)*((1-fx)*a[y0*nx+x0]+fx*a[y0*nx+x1])+fy*((1-fx)*a[y1*nx+x0]+fx*a[y1*nx+x1]);
            }
        }return out;
    }
    public static ImagePlus apply(ImagePlus src,double blockUm,double gamma,String folder) throws Exception {
        if(src.getNChannels()!=1 || src.getNFrames()!=1)throw new IllegalArgumentException("Single-channel ZYX input required");
        double sx=src.getCalibration().pixelWidth,sy=src.getCalibration().pixelHeight;
        if(!(sx>0&&sy>0&&blockUm>0&&gamma>0))throw new IllegalArgumentException("Invalid scale or preprocessing settings");
        int w=src.getWidth(),h=src.getHeight(),nz=src.getStackSize();
        int bx=Math.max(1,Math.min(w,(int)Math.round(blockUm/sx))),by=Math.max(1,Math.min(h,(int)Math.round(blockUm/sy)));
        int nx=w<=bx?1:(int)Math.ceil(1.2*w/bx),ny=h<=by?1:(int)Math.ceil(1.2*h/by);
        double[] low=new double[nx*ny],high=new double[nx*ny];double gmin=Double.POSITIVE_INFINITY,gmax=Double.NEGATIVE_INFINITY;
        for(int z=1;z<=nz;z++){
            float[] pixels=(float[])src.getStack().getProcessor(z).convertToFloatProcessor().getPixels();
            for(float v:pixels){if(!Float.isFinite(v))throw new IllegalArgumentException("Nonfinite intensity");gmin=Math.min(gmin,v);gmax=Math.max(gmax,v);}
            double[] lo=new double[nx*ny],hi=new double[nx*ny];
            for(int j=0;j<ny;j++)for(int i=0;i<nx;i++){
                int x0=nx==1?0:(int)((double)i*(w-bx)/(nx-1)),y0=ny==1?0:(int)((double)j*(h-by)/(ny-1));
                float[] tile=new float[bx*by];for(int y=0;y<by;y++)System.arraycopy(pixels,(y0+y)*w+x0,tile,y*bx,bx);
                Arrays.sort(tile);lo[j*nx+i]=quantile(tile,.01);hi[j*nx+i]=quantile(tile,.99);
            }
            // Fill locally flat tiles from their nearest non-flat neighbor in this Z.
            for(int j=0;j<ny;j++)for(int i=0;i<nx;i++)if(hi[j*nx+i]-lo[j*nx+i]<1e-3){
                int nearest=-1;double best=Double.POSITIVE_INFINITY;
                for(int q=0;q<hi.length;q++)if(hi[q]-lo[q]>=1e-3){double d=(q/nx-j)*(q/nx-j)+(q%nx-i)*(q%nx-i);if(d<best){best=d;nearest=q;}}
                if(nearest>=0){low[j*nx+i]+=lo[nearest]/nz;high[j*nx+i]+=hi[nearest]/nz;}
                else{low[j*nx+i]+=lo[j*nx+i]/nz;high[j*nx+i]+=hi[j*nx+i]/nz;}
            }else{low[j*nx+i]+=lo[j*nx+i]/nz;high[j*nx+i]+=hi[j*nx+i]/nz;}
        }
        low=resize(smooth(low,nx,ny),nx,ny,w,h);high=resize(smooth(high,nx,ny),nx,ny,w,h);
        // A 2% global-range floor bounds amplification in near-empty regions.
        double floor=Math.max(1e-6,(gmax-gmin)*.02);ImageStack stack=new ImageStack(w,h);
        for(int z=1;z<=nz;z++){
            float[] in=(float[])src.getStack().getProcessor(z).convertToFloatProcessor().getPixels(),out=new float[w*h];
            for(int i=0;i<out.length;i++)out[i]=(float)Math.pow(Math.max(0,Math.min(1,(in[i]-low[i])/Math.max(floor,high[i]-low[i]))),gamma);
            stack.addSlice(new FloatProcessor(w,h,out));
        }
        ImagePlus result=new ImagePlus("Nuc_Detection_LocalNorm",stack);result.setCalibration(src.getCalibration().copy());result.setDimensions(1,nz,1);
        if(folder!=null&&!folder.isEmpty()){
            Path dir=Paths.get(folder);Files.createDirectories(dir);
            for(String name:new String[]{"SL3D_Nuclear_Detection_Input.tif","SL3D_LocalNorm_Low_Map.tif","SL3D_LocalNorm_High_Map.tif","SL3D_LocalNorm.json"})if(Files.exists(dir.resolve(name)))throw new java.io.IOException("Preprocessing output exists: "+name);
            FileSaver fs=new FileSaver(result);boolean saved=nz>1?fs.saveAsTiffStack(dir.resolve("SL3D_Nuclear_Detection_Input.tif").toString()):fs.saveAsTiff(dir.resolve("SL3D_Nuclear_Detection_Input.tif").toString());if(!saved)throw new java.io.IOException("Cannot save corrected input");
            float[] l=new float[w*h],u=new float[w*h];for(int i=0;i<l.length;i++){l[i]=(float)low[i];u[i]=(float)high[i];}
            ImagePlus li=new ImagePlus("Low percentile map",new FloatProcessor(w,h,l)),ui=new ImagePlus("High percentile map",new FloatProcessor(w,h,u));li.setCalibration(src.getCalibration().copy());ui.setCalibration(src.getCalibration().copy());
            if(!new FileSaver(li).saveAsTiff(dir.resolve("SL3D_LocalNorm_Low_Map.tif").toString())||!new FileSaver(ui).saveAsTiff(dir.resolve("SL3D_LocalNorm_High_Map.tif").toString()))throw new java.io.IOException("Cannot save normalization maps");
            String json="{\"version\":\"2.0.0\",\"engine\":\"SL3D_JAVA_LOCAL_PERCENTILE_V1\",\"shared_z_map\":true,\"block_um\":"+blockUm+",\"block_xy_px\":["+bx+","+by+"],\"percentiles\":[1,99],\"grid_smoothing_sigma\":1,\"gamma\":"+gamma+",\"denominator_floor\":"+floor+",\"shape_zyx\":["+nz+","+h+","+w+"],\"scale_um_zyx\":["+src.getCalibration().pixelDepth+","+sy+","+sx+"],\"raw_unchanged\":true}";
            Files.write(dir.resolve("SL3D_LocalNorm.json"),json.getBytes(StandardCharsets.UTF_8));
        }return result;
    }
}
