package sl3dv2;

import ij.ImagePlus;
import ij.ImageStack;
import ij.io.FileSaver;
import ij.process.ShortProcessor;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Native ImageJ uint16 TIFF export; exact calibration is also recorded in JSON. */
public final class SL3DNativeIO {
    static void saveTiff(ImagePlus image,Path path) throws Exception {
        if(Files.exists(path))throw new IllegalStateException("Output exists: "+path);
        if((long)image.getWidth()*image.getHeight()*image.getStackSize()*2>=0xffffffffL-16777216L)
            throw new IllegalArgumentException("Classic TIFF limit exceeded; split this image before analysis");
        FileSaver saver=new FileSaver(image);
        boolean saved=image.getStackSize()>1?saver.saveAsTiffStack(path.toString()):saver.saveAsTiff(path.toString());
        if(!saved||!Files.isRegularFile(path))throw new IllegalStateException("TIFF save failed: "+path);
    }
    public static void save(ImagePlus labels,String folder) throws Exception {
        if(labels.getBitDepth()!=16||labels.getNChannels()!=1||labels.getNFrames()!=1)throw new IllegalArgumentException("Single-channel uint16 labels required");
        int w=labels.getWidth(),h=labels.getHeight(),nz=labels.getStackSize();
        double sx=labels.getCalibration().pixelWidth,sy=labels.getCalibration().pixelHeight,sz=labels.getCalibration().pixelDepth;
        for(double s:new double[]{sz,sy,sx})if(!(s>0)||!Double.isFinite(s))throw new IllegalArgumentException("Positive finite calibration required");
        ImagePlus primary=labels.duplicate();primary.setCalibration(labels.getCalibration().copy());
        try{saveTiff(primary,Paths.get(folder,"SL3D_Labels.tif"));}finally{primary.close();}
        int f=Math.max(1,(int)Math.ceil(Math.max(w,h)/4096.)),nw=(w+f-1)/f,nh=(h+f-1)/f;
        ImageStack stack=new ImageStack(nw,nh);
        // Fetch once per Z plane: zero-range planes otherwise rescan their extrema for every pixel.
        for(int z=0;z<nz;z++){ij.process.ImageProcessor plane=labels.getStack().getProcessor(z+1);short[] a=new short[nw*nh];for(int y=0;y<nh;y++)for(int x=0;x<nw;x++)a[y*nw+x]=(short)plane.get(x*f,y*f);stack.addSlice(new ShortProcessor(nw,nh,a,null));}
        ImagePlus napari=new ImagePlus("SL3D_Napari_Labels",stack);napari.setCalibration(labels.getCalibration().copy());napari.getCalibration().pixelWidth=sx*f;napari.getCalibration().pixelHeight=sy*f;
        try{saveTiff(napari,Paths.get(folder,"SL3D_Napari_Labels.tif"));}finally{napari.close();}
        Map<String,Object> record=SL3DNativeRepair.map("version","2.1.0","dtype","uint16","axes","ZYX","background",0,
            "primary_labels","SL3D_Labels.tif","napari_labels","SL3D_Napari_Labels.tif",
            "native_shape_zyx",Arrays.asList(nz,h,w),"napari_shape_zyx",Arrays.asList(nz,nh,nw),"downsample_xy",f,
            "primary_scale_um_zyx",Arrays.asList(sz,sy,sx),"napari_scale_um_zyx",Arrays.asList(sz,sy*f,sx*f),
            "unit","um","max_texture_target",4096,"XY_border_policy","Keep","Z_border_policy","Keep",
            "format","ImageJ TIFF; not OME; use this JSON for full-precision physical scale","external_runtime",false);
        Files.write(Paths.get(folder,"SL3D_Napari_Display.json"),(SL3DNativeRepair.json(record)+"\n").getBytes(StandardCharsets.UTF_8));
    }
}
