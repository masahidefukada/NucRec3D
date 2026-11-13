package sl3dv2;

import ij.ImagePlus;
import ij.ImageStack;
import ij.process.ShortProcessor;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** In-process Java port of the v1.0.15 terminal/cap engine. No external runtime. */
public final class SL3DNativeRepair {
    static final double CORE=.65, BG=.8, SMOOTH=.20;
    static final int MIN=30;
    static final double EPS=1.1920928955078125e-7;
    public static final class Result {
        public final int[] labels;
        public final Map<String,Object> audit;
        Result(int[] a,Map<String,Object> b){labels=a;audit=b;}
    }
    static Map<String,Object> map(Object... items){
        Map<String,Object> out=new LinkedHashMap<String,Object>();
        for(int i=0;i<items.length;i+=2)out.put(String.valueOf(items[i]),items[i+1]);
        return out;
    }
    static int size(int w,int h,int nz){
        long n=(long)w*h*nz;
        if(w<1||h<1||nz<1||n>Integer.MAX_VALUE-8)throw new IllegalArgumentException("Invalid or too-large stack");
        return (int)n;
    }
    static final class Box {
        int x0,y0,z0,x1,y1,z1,n;
        Box(int w,int h,int nz){x0=w;y0=h;z0=nz;}
        void add(int x,int y,int z){x0=Math.min(x0,x);y0=Math.min(y0,y);z0=Math.min(z0,z);x1=Math.max(x1,x+1);y1=Math.max(y1,y+1);z1=Math.max(z1,z+1);n++;}
    }
    static Box[] bounds(int[] a,int w,int h,int nz){
        int max=0;for(int v:a)max=Math.max(max,v);
        Box[] b=new Box[max+1];int wh=w*h;
        for(int z=0;z<nz;z++)for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int v=a[z*wh+y*w+x];if(v==0)continue;
            if(b[v]==null)b[v]=new Box(w,h,nz);b[v].add(x,y,z);
        }return b;
    }
    static int[] ids(Box[] b){int n=0;for(int i=1;i<b.length;i++)if(b[i]!=null)n++;int[] ids=new int[n];int k=0;for(int i=1;i<b.length;i++)if(b[i]!=null)ids[k++]=i;return ids;}
    static int count(boolean[] a){int n=0;for(boolean v:a)if(v)n++;return n;}
    static int count(int[] a,int id){int n=0;for(int v:a)if(v==id)n++;return n;}
    static boolean[] mask(int[] a,int offset,int n,int id){boolean[] m=new boolean[n];for(int p=0;p<n;p++)m[p]=a[offset+p]==id;return m;}
    static int[] crop(int[] a,int W,int H,int nz,int x0,int y0,int w,int h){int[] o=new int[size(w,h,nz)];for(int z=0;z<nz;z++)for(int y=0;y<h;y++)System.arraycopy(a,z*W*H+(y+y0)*W+x0,o,z*w*h+y*w,w);return o;}
    static float[] crop(float[] a,int W,int H,int nz,int x0,int y0,int w,int h){float[] o=new float[size(w,h,nz)];for(int z=0;z<nz;z++)for(int y=0;y<h;y++)System.arraycopy(a,z*W*H+(y+y0)*W+x0,o,z*w*h+y*w,w);return o;}
    static void pasteChanges(int[] out,int[] old,int[] changed,int W,int H,int nz,int x0,int y0,int w,int h){for(int z=0;z<nz;z++)for(int y=0;y<h;y++)for(int x=0;x<w;x++){int p=z*w*h+y*w+x;if(old[p]!=changed[p])out[z*W*H+(y+y0)*W+x+x0]=changed[p];}}

    // Exact sampled Euclidean distance to an in-array zero, via separable squared EDT.
    // scipy's all-foreground special case uses its implicit feature at (-1,0).
    public static double[] edt(boolean[] foreground,int w,int h,double sy,double sx){
        if(foreground.length!=w*h)throw new IllegalArgumentException("EDT dimensions");
        boolean anyZero=false;for(boolean v:foreground)if(!v){anyZero=true;break;}
        double[] d=new double[w*h];
        if(!anyZero){for(int y=0;y<h;y++)for(int x=0;x<w;x++)d[y*w+x]=Math.sqrt((y+1.)*(y+1.)*sy*sy+(double)x*x*sx*sx);return d;}
        double[] f=new double[Math.max(w,h)],line=new double[f.length];
        for(int y=0;y<h;y++){for(int x=0;x<w;x++)f[x]=foreground[y*w+x]?Double.POSITIVE_INFINITY:0;edt1(f,line,w,sx*sx);System.arraycopy(line,0,d,y*w,w);}
        for(int x=0;x<w;x++){for(int y=0;y<h;y++)f[y]=d[y*w+x];edt1(f,line,h,sy*sy);for(int y=0;y<h;y++)d[y*w+x]=Math.sqrt(Math.max(0,line[y]));}
        return d;
    }
    static void edt1(double[] f,double[] out,int n,double step2){
        int[] v=new int[n];double[] t=new double[n+1];int k=-1;
        for(int q=0;q<n;q++){
            if(!Double.isFinite(f[q]))continue;
            double s=Double.NEGATIVE_INFINITY;
            while(k>=0){int j=v[k];s=((f[q]-f[j])/step2+(double)q*q-(double)j*j)/(2.*(q-j));if(s>t[k])break;k--;}
            k++;v[k]=q;t[k]=k==0?Double.NEGATIVE_INFINITY:s;t[k+1]=Double.POSITIVE_INFINITY;
        }
        if(k<0){Arrays.fill(out,0,n,Double.POSITIVE_INFINITY);return;}
        int j=0;for(int q=0;q<n;q++){while(t[j+1]<q)j++;double dx=q-v[j];out[q]=f[v[j]]+dx*dx*step2;}
    }
    static int reflect(int i,int n){while(i<0||i>=n)i=i<0?-i-1:2*n-i-1;return i;}
    public static float[] gaussian(float[] a,int w,int h,int nz,double sz,double sy,double sx){
        float[] current=a.clone();int[] dims={nz,h,w},strides={w*h,w,1};double[] sigma={SMOOTH/sz,SMOOTH/sy,SMOOTH/sx};
        for(int axis=0;axis<3;axis++){
            double s=sigma[axis];if(s<=1e-15)continue;int radius=(int)(4*s+.5);double[] kernel=new double[radius+1];
            double sum=0;for(int d=0;d<=radius;d++){kernel[d]=Math.exp(-.5*d*d/(s*s));sum+=kernel[d]*(d==0?1:2);}
            for(int d=0;d<=radius;d++)kernel[d]/=sum;
            float[] result=new float[a.length];int stride=strides[axis],dim=dims[axis];
            for(int p=0;p<a.length;p++){
                int coordinate=(p/stride)%dim;double value=kernel[0]*current[p];
                for(int d=radius;d>=1;d--)value+=kernel[d]*((double)current[p+(reflect(coordinate-d,dim)-coordinate)*stride]+current[p+(reflect(coordinate+d,dim)-coordinate)*stride]);
                result[p]=(float)value;
            }current=result;
        }return current;
    }
    static float median(float[] a){if(a.length==0)return Float.NaN;float[] b=a.clone();Arrays.sort(b);int n=b.length;return n%2==1?b[n/2]:(b[n/2-1]+b[n/2])/2f;}
    static double median(double[] a){if(a.length==0)return Double.NaN;double[] b=a.clone();Arrays.sort(b);int n=b.length;return n%2==1?b[n/2]:(b[n/2-1]+b[n/2])/2;}
    static float quantile(float[] a,double q){float[] b=a.clone();Arrays.sort(b);double pos=(b.length-1)*q;int i=(int)pos;float t=(float)(pos-i),lo=b[i],hi=b[Math.min(i+1,b.length-1)],diff=hi-lo;return t>=.5f?hi-diff*(1-t):lo+diff*t;}
    static float[] values(float[] a,int offset,boolean[] m){float[] b=new float[count(m)];int k=0;for(int p=0;p<m.length;p++)if(m[p])b[k++]=a[offset+p];return b;}
    static float[] background(float[] sm,int[] b,int off,boolean[] ring,int i,int j){int n=0;for(int p=0;p<ring.length;p++)if(ring[p]&&(b[off+p]==0||b[off+p]==i||b[off+p]==j))n++;float[] a=new float[n];n=0;for(int p=0;p<ring.length;p++)if(ring[p]&&(b[off+p]==0||b[off+p]==i||b[off+p]==j))a[n++]=sm[off+p];return a;}
    static float noise(float[] a){float m=median(a);float[] delta=new float[a.length];for(int p=0;p<a.length;p++)delta[p]=Math.abs(a[p]-m);return median(delta);}
    static boolean[] core(int[] a,int off,int w,int h,int id,double sy,double sx){double[] d=edt(mask(a,off,w*h,id),w,h,sy,sx);boolean[] m=new boolean[d.length];for(int p=0;p<d.length;p++)m[p]=d[p]>=CORE;return m;}
    static boolean[] ring(int[] a,int off,int w,int h,int id,double sy,double sx){boolean[] invert=mask(a,off,w*h,id);for(int p=0;p<invert.length;p++)invert[p]=!invert[p];double[] d=edt(invert,w,h,sy,sx);boolean[] r=new boolean[d.length];for(int p=0;p<d.length;p++)r[p]=d[p]<=BG&&a[off+p]==0;return r;}

    static final class Components {int[] a,sizes;int n;Components(int[] a,int[] s,int n){this.a=a;this.sizes=s;this.n=n;}}
    static Components components(int[] a,int w,int h,int nz,int id){
        int[] cc=new int[a.length],queue=new int[a.length],sizes=new int[a.length+1];int n=0,wh=w*h;
        for(int p=0;p<a.length;p++)if(a[p]==id&&cc[p]==0){
            n++;int first=0,last=0;queue[last++]=p;cc[p]=n;
            while(first<last){int at=queue[first++],z=at/wh,y=(at%wh)/w,x=at%w;sizes[n]++;
                for(int dz=-1;dz<=1;dz++)for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    int xx=x+dx,yy=y+dy,zz=z+dz;if(xx<0||xx>=w||yy<0||yy>=h||zz<0||zz>=nz)continue;
                    int q=zz*wh+yy*w+xx;if(a[q]==id&&cc[q]==0){cc[q]=n;queue[last++]=q;}
                }
            }
        }return new Components(cc,Arrays.copyOf(sizes,n+1),n);
    }
    static final class Entry {double value;int age,p;Entry(double v,int t,int p){value=v;age=t;this.p=p;}}
    static final class Heap {
        ArrayList<Entry> a=new ArrayList<Entry>();
        boolean less(Entry x,Entry y){return x.value!=y.value?x.value<y.value:x.age<y.age;}
        void push(Entry e){int child=a.size();a.add(e);while(child>0){int parent=(child-1)/2;if(!less(a.get(child),a.get(parent)))break;Entry temp=a.get(parent);a.set(parent,a.get(child));a.set(child,temp);child=parent;}}
        Entry pop(){Entry out=a.get(0),last=a.remove(a.size()-1);if(a.isEmpty())return out;a.set(0,last);int i=0;while(true){int l=2*i+1,r=l+1,k=i;if(l>=a.size())break;if(less(a.get(l),a.get(i)))k=l;if(r<a.size()&&less(a.get(r),a.get(k)))k=r;if(k==i)break;Entry t=a.get(i);a.set(i,a.get(k));a.set(k,t);i=k;}return out;}
    }
    public static int[] watershed(float[] elevation,int[] markers,boolean[] union,int w,int h){
        int[] out=markers.clone();Heap heap=new Heap();int age=1;
        for(int p=0;p<out.length;p++)if(out[p]!=0)heap.push(new Entry(elevation[p],0,p));
        int[] dx={0,-1,1,0,-1,1,-1,1},dy={-1,0,0,1,-1,-1,1,1};
        while(!heap.a.isEmpty()){
            Entry e=heap.pop();int x=e.p%w,y=e.p/w;
            for(int k=0;k<8;k++){int xx=x+dx[k],yy=y+dy[k];if(xx<0||xx>=w||yy<0||yy>=h)continue;int q=yy*w+xx;
                if(!union[q]||out[q]!=0)continue;out[q]=out[e.p];heap.push(new Entry(Math.max(elevation[q],e.value),++age,q));
            }
        }return out;
    }
    static float[] gradient(float[] a,int off,int w,int h,double sy,double sx){
        float[] g=new float[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            float gy=y==0?(float)((a[off+w+x]-a[off+x])/sy):y==h-1?(float)((a[off+y*w+x]-a[off+(y-1)*w+x])/sy):(float)((a[off+(y+1)*w+x]-a[off+(y-1)*w+x])/(2*sy));
            float gx=x==0?(float)((a[off+y*w+1]-a[off+y*w])/sx):x==w-1?(float)((a[off+y*w+x]-a[off+y*w+x-1])/sx):(float)((a[off+y*w+x+1]-a[off+y*w+x-1])/(2*sx));
            g[y*w+x]=(float)Math.hypot(gx,gy);
        }return g;
    }
    static final class Candidate {
        int target,invader,ref,dir,low,high;double invasion1,invasion2;
        Candidate(int t,int i,int r,int d,double v,double v2){target=t;invader=i;ref=r;dir=d;low=Math.min(t,i);high=Math.max(t,i);invasion1=v;invasion2=v2;}
        Map<String,Object> report(){return map("ids",Arrays.asList(low,high),"invaded_id",target,"invader_id",invader,"reference_Z",ref+1,"direction",dir,"invasion",Arrays.asList(invasion1,invasion2));}
        int start(){return dir==1?ref+1:0;}int end(int nz){return dir==1?nz-1:ref-1;}
    }
    static boolean compete(Candidate a,Candidate b,int nz){return (a.low==b.low||a.low==b.high||a.high==b.low||a.high==b.high)&&Math.max(a.start(),b.start())<=Math.min(a.end(nz),b.end(nz));}
    static List<Integer> outward(int ref,int dir,int nz){List<Integer> zs=new ArrayList<Integer>();for(int z=ref+dir;z>=0&&z<nz;z+=dir)zs.add(z);return zs;}

    static Result terminal(float[] raw,int[] labels,int[] high,int w,int h,int nz,double sz,double sy,double sx){
        int wh=w*h;int[] out=labels.clone();Box[] bounds=bounds(labels,w,h,nz);int[] ids=ids(bounds);int max=bounds.length;
        int[][] areas=new int[max][nz],hi=new int[max][nz];double[][] support=new double[max][nz];
        for(int z=0;z<nz;z++)for(int p=0;p<wh;p++){int id=labels[z*wh+p];if(id>0){areas[id][z]++;if(high[z*wh+p]>0)hi[id][z]++;}}
        for(int id:ids)for(int z=0;z<nz;z++)support[id][z]=areas[id][z]==0?0:(double)hi[id][z]/areas[id][z];
        Map<String,Candidate> grouped=new LinkedHashMap<String,Candidate>();
        for(int dir:new int[]{1,-1})for(int ref=0;ref<nz;ref++){
            if(ref+2*dir<0||ref+2*dir>=nz||ref-2*dir<0||ref-2*dir>=nz)continue;
            for(int target:ids){
                boolean stable=true;for(int k=0;k<3;k++)if(areas[target][ref-dir*k]<MIN)stable=false;if(!stable)continue;
                Box bb=bounds[target];int rw=bb.x1-bb.x0,rh=bb.y1-bb.y0;
                int[] slice=new int[rw*rh];for(int y=0;y<rh;y++)System.arraycopy(labels,ref*wh+(bb.y0+y)*w+bb.x0,slice,y*rw,rw);
                boolean[] core=core(slice,0,rw,rh,target,sy,sx);int nc=count(core);if(nc<MIN)continue;
                for(int k=0;k<3;k++){int seen=0;for(int p=0;p<core.length;p++)if(core[p]&&labels[(ref-dir*k)*wh+(bb.y0+p/rw)*w+bb.x0+p%rw]==target)seen++;if((double)seen/nc<.90)stable=false;}
                if(!stable)continue;
                int[] seen=new int[max];for(int p=0;p<core.length;p++)if(core[p])seen[labels[(ref+dir)*wh+(bb.y0+p/rw)*w+bb.x0+p%rw]]++;
                int invader=0,number=0;for(int id:ids)if(id!=target&&(double)seen[id]/nc>=.20){invader=id;number++;}if(number!=1)continue;
                int c2=0;for(int p=0;p<core.length;p++)if(core[p]&&labels[(ref+2*dir)*wh+(bb.y0+p/rw)*w+bb.x0+p%rw]==invader)c2++;
                if((double)c2/nc<.50)continue;
                for(int k=0;k<3;k++)if(areas[invader][ref-dir*k]<MIN)stable=false;if(!stable)continue;
                for(int id:new int[]{target,invader}){int n=0;for(int z=ref;z>=0&&z<nz;z-=dir)if(support[id][z]>=.50)n++;if(n<3)stable=false;}
                if(!stable)continue;boolean weakPair=false;List<Integer> oz=outward(ref,dir,nz);
                for(int k=1;k<oz.size();k++)if(support[invader][oz.get(k-1)]<.50&&support[invader][oz.get(k)]<.50)weakPair=true;
                if(!weakPair)continue;
                Candidate c=new Candidate(target,invader,ref,dir,(double)seen[invader]/nc,(double)c2/nc);
                String key=c.low+","+c.high+","+dir;Candidate old=grouped.get(key);if(old==null||dir*ref<dir*old.ref)grouped.put(key,c);
            }
        }
        List<Candidate> candidates=new ArrayList<Candidate>(grouped.values());
        Collections.sort(candidates,new Comparator<Candidate>(){public int compare(Candidate a,Candidate b){int k=Integer.compare(a.low,b.low);if(k==0)k=Integer.compare(a.high,b.high);if(k==0)k=Integer.compare(a.dir,b.dir);return k;}});
        List<Object> audit=new ArrayList<Object>();Set<Integer> changedIds=new TreeSet<Integer>();
        for(Candidate c:candidates){
            Map<String,Object> rec=c.report();audit.add(rec);boolean conflict=false;
            for(Candidate other:candidates)if(other!=c&&compete(c,other,nz))conflict=true;
            if(conflict){rec.put("decision","DEFER_COMPETING_PAIR_OR_END");continue;}
            int[] pair={c.low,c.high};Box aa=bounds[pair[0]],bb=bounds[pair[1]];
            int py=(int)Math.ceil((BG+4*SMOOTH)/sy),px=(int)Math.ceil((BG+4*SMOOTH)/sx);
            int x0=Math.max(0,Math.min(aa.x0,bb.x0)-px),y0=Math.max(0,Math.min(aa.y0,bb.y0)-py);
            int x1=Math.min(w,Math.max(aa.x1,bb.x1)+px),y1=Math.min(h,Math.max(aa.y1,bb.y1)+py),rw=x1-x0,rh=y1-y0,rwh=rw*rh;
            int[] b=crop(labels,w,h,nz,x0,y0,rw,rh);float[] sm=gaussian(crop(raw,w,h,nz,x0,y0,rw,rh),rw,rh,nz,sz,sy,sx);
            boolean[][] cores=new boolean[2][],rings=new boolean[2][];double[] reference=new double[2];double[][] contrast=new double[2][nz];
            List<Integer> oz=outward(c.ref,c.dir,nz),rz=new ArrayList<Integer>();for(int k=0;k<5;k++){int z=c.ref-c.dir*k;if(z>=0&&z<nz)rz.add(z);}
            Set<Integer> zall=new TreeSet<Integer>(rz);zall.addAll(oz);Map<String,Object> deltas=new LinkedHashMap<String,Object>(),evidence=new LinkedHashMap<String,Object>();boolean reliable=true;
            for(int k=0;k<2;k++){
                int id=pair[k];cores[k]=core(b,c.ref*rwh,rw,rh,id,sy,sx);rings[k]=ring(b,c.ref*rwh,rw,rh,id,sy,sx);
                if(count(cores[k])<MIN||count(rings[k])<MIN){reliable=false;break;}
                List<Object> rows=new ArrayList<Object>();
                for(int z:zall){float[] bg=background(sm,b,z*rwh,rings[k],pair[0],pair[1]);if(bg.length<MIN){reliable=false;break;}
                    double background=quantile(bg,.75),signal=median(values(sm,z*rwh,cores[k]));contrast[k][z]=signal-background;
                    rows.add(map("Z",z+1,"contrast",contrast[k][z],"background",background,"core",signal,"background_samples",bg.length));
                }
                if(!reliable)break;double[] d=new double[rz.size()];for(int j=0;j<rz.size();j++)d[j]=contrast[k][rz.get(j)];reference[k]=median(d);deltas.put(""+id,reference[k]);
                if(reference[k]<=Math.max(2*noise(values(sm,c.ref*rwh,rings[k])),EPS)){reliable=false;break;}
                evidence.put(""+id,rows);
            }
            rec.put("roi_xy",Arrays.asList(x0,y0,x1,y1));rec.put("reference_contrast",deltas);rec.put("evidence",evidence);
            if(!reliable){rec.put("decision","DEFER_UNRELIABLE_REFERENCE_BACKGROUND");continue;}
            int[] stops={-1,-1};
            for(int k=0;k<2;k++){
                int streak=0;for(int pos=0;pos<oz.size();pos++){
                    int z=oz.get(pos);streak=contrast[k][z]<.25*reference[k]?streak+1:0;
                    if(streak>=2){int first=pos-1;boolean highAfter=false;for(int j=first;j<oz.size();j++)if(support[pair[k]][oz.get(j)]>=.5)highAfter=true;
                        if(highAfter){reliable=false;rec.put("decision","DEFER_HIGH_SUPPORT_AFTER_SIGNAL_LOSS");}else stops[k]=first;break;}
                }
            }
            if(!reliable)continue;
            Map<String,Object> firstRemoved=new LinkedHashMap<String,Object>();for(int k=0;k<2;k++)if(stops[k]>=0)firstRemoved.put(""+pair[k],oz.get(stops[k])+1);rec.put("first_removed_Z",firstRemoved);
            if(stops[0]<0&&stops[1]<0){rec.put("decision","DEFER_NO_CONFIRMED_SIGNAL_LOSS");continue;}
            int[] proposed=b.clone(),template=new int[rwh];for(int k=0;k<2;k++)for(int p=0;p<rwh;p++)if(cores[k][p])template[p]=pair[k];boolean failed=false;
            for(int pos=0;pos<oz.size();pos++){
                int z=oz.get(pos);boolean[] union=new boolean[rwh];int[] markers=new int[rwh];boolean any=false;
                for(int p=0;p<rwh;p++){int v=b[z*rwh+p];union[p]=v==pair[0]||v==pair[1];any|=union[p];if(union[p])markers[p]=template[p];}
                if(!any)continue;
                int[] split=watershed(gradient(sm,z*rwh,rw,rh,sy,sx),markers,union,rw,rh);
                for(int p=0;p<rwh;p++)if(union[p]&&split[p]==0){failed=true;break;}
                if(failed)break;
                for(int p=0;p<rwh;p++)if(union[p]){int v=split[p];for(int k=0;k<2;k++)if(stops[k]>=0&&pos>=stops[k]&&v==pair[k])v=0;proposed[z*rwh+p]=v;}
            }
            if(failed){rec.put("decision","DEFER_UNSEEDED_COMPONENT");continue;}
            Map<String,Object> guards=new LinkedHashMap<String,Object>();
            for(int id:pair){int old=count(b,id),now=count(proposed,id),oldcc=components(b,rw,rh,nz,id).n,newcc=components(proposed,rw,rh,nz,id).n;guards.put(""+id,map("before_voxels",old,"after_voxels",now,"before_components",oldcc,"after_components",newcc));if(now<.5*old||newcc>oldcc||newcc==0)failed=true;}
            rec.put("checks",guards);if(failed){rec.put("decision","DEFER_VOLUME_OR_CONNECTIVITY_GUARD");continue;}
            int changes=0;for(int p=0;p<b.length;p++)if(b[p]!=proposed[p])changes++;
            if(changes==0){rec.put("decision","NO_CHANGE");continue;}
            pasteChanges(out,b,proposed,w,h,nz,x0,y0,rw,rh);rec.put("decision","APPLY_LOCAL_SPLIT_AND_ENDPOINT");rec.put("changed_voxels",changes);for(int id:pair)changedIds.add(id);
        }
        int changed=0;for(int p=0;p<labels.length;p++){if(out[p]!=labels[p])changed++;if(out[p]>0&&labels[p]==0)throw new IllegalStateException("Foreground growth");}
        Map<String,Object> options=map("core_um",CORE,"background_um",BG,"smooth_um",SMOOTH,"invasion_fraction",.20,"persistent_fraction",.50,"high_fraction",.50,"min_high_slices",3,"stable_slices",3,"reference_slices",5,"endpoint_fraction",.25,"confirm_slices",2,"min_samples",MIN,"min_remaining_fraction",.50);
        return new Result(out,map("version","1.0.12","options",options,"scale_um_zyx",Arrays.asList(sz,sy,sx),"index_convention","Z one-based, XY zero-based","candidates",audit,"changed_ids",changedIds,"total_changed_voxels",changed));
    }

    static final class Cap {int small,big,dir;double coverage;Cap(int s,int b,int d,double c){small=s;big=b;dir=d;coverage=c;}}
    static Result caps(float[] raw,int[] base,int w,int h,int nz,double sz,double sy,double sx){
        int[] out=base.clone();Box[] boxes=bounds(base,w,h,nz);int[] ids=ids(boxes);boolean[][] projection=new boolean[boxes.length][];int[][] areas=new int[boxes.length][nz];int[] footprints=new int[boxes.length];
        for(int id:ids){Box b=boxes[id];int rw=b.x1-b.x0,rh=b.y1-b.y0;projection[id]=new boolean[rw*rh];for(int z=b.z0;z<b.z1;z++)for(int y=b.y0;y<b.y1;y++)for(int x=b.x0;x<b.x1;x++)if(base[z*w*h+y*w+x]==id){projection[id][(y-b.y0)*rw+x-b.x0]=true;areas[id][z]++;}footprints[id]=count(projection[id]);}
        List<Cap> candidates=new ArrayList<Cap>();
        for(int small:ids){Box s=boxes[small];for(int big:ids){Box b=boxes[big];if(s.n>.35*b.n)continue;
            int x0=Math.max(s.x0,b.x0),x1=Math.min(s.x1,b.x1),y0=Math.max(s.y0,b.y0),y1=Math.min(s.y1,b.y1);if(x1<=x0||y1<=y0)continue;int overlap=0;
            for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)if(projection[small][(y-s.y0)*(s.x1-s.x0)+x-s.x0]&&projection[big][(y-b.y0)*(b.x1-b.x0)+x-b.x0])overlap++;
            double coverage=(double)overlap/footprints[small];if(coverage<.70)continue;int max=0;for(int n:areas[big])max=Math.max(max,n);int first=-1,last=-1;
            for(int z=0;z<nz;z++)if(areas[big][z]>=.65*max){if(first<0)first=z;last=z;}
            if(first<0)continue;int dir=s.z1<=first+3?-1:(s.z0>=last-2?1:0);if(dir!=0)candidates.add(new Cap(small,big,dir,coverage));
        }}
        Set<Integer> used=new HashSet<Integer>();List<Object> audit=new ArrayList<Object>();Map<String,Object> idMap=new LinkedHashMap<String,Object>();
        for(Cap c:candidates){
            int small=c.small,big=c.big;Map<String,Object> rec=map("satellite",small,"parent",big,"direction",c.dir,"projection_coverage",c.coverage);audit.add(rec);
            int partners=0;for(Cap other:candidates)if(other.small==small)partners++;
            if(partners!=1){rec.put("decision","DEFER_AMBIGUOUS_PARENT");continue;}
            if(used.contains(small)||used.contains(big)){rec.put("decision","DEFER_COMPETING_ID");continue;}
            Box s=boxes[small],b=boxes[big];int pad=(int)Math.ceil(1.2/Math.min(sx,sy));
            int x0=Math.max(0,Math.min(s.x0,b.x0)-pad),x1=Math.min(w,Math.max(s.x1,b.x1)+pad),y0=Math.max(0,Math.min(s.y0,b.y0)-pad),y1=Math.min(h,Math.max(s.y1,b.y1)+pad),rw=x1-x0,rh=y1-y0,wh=rw*rh;
            int[] a=crop(base,w,h,nz,x0,y0,rw,rh);float[] sm=gaussian(crop(raw,w,h,nz,x0,y0,rw,rh),rw,rh,nz,sz,sy,sx);
            int max=0;for(int n:areas[big])max=Math.max(max,n);int ref=-1;for(int z=0;z<nz;z++)if(areas[big][z]>=.65*max){if(ref<0||c.dir>0)ref=z;}
            boolean[] core=core(a,ref*wh,rw,rh,big,sy,sx),ring=ring(a,ref*wh,rw,rh,big,sy,sx);
            if(count(core)<MIN||count(ring)<MIN){rec.put("decision","DEFER_REFERENCE");continue;}
            float[] delta=new float[3];int nr=0;for(int k=0;k<3;k++){int z=ref-c.dir*k;if(z>=0&&z<nz)delta[nr++]=median(values(sm,z*wh,core))-quantile(values(sm,z*wh,ring),.75);}
            double contrast=median(Arrays.copyOf(delta,nr)),noise=noise(values(sm,ref*wh,ring));
            if(contrast<=Math.max(2*noise,EPS)){rec.put("decision","DEFER_LOW_CONTRAST");continue;}
            int[] proposed=a.clone();for(int z:outward(ref,c.dir,nz)){
                float[] bg=background(sm,a,z*wh,ring,big,small);if(bg.length<MIN)continue;double threshold=quantile(bg,.75)+.25*contrast;
                // numpy float32 comparisons cast a weak Python float threshold to float32.
                float cutoff=(float)threshold;
                for(int p=0;p<wh;p++){int v=a[z*wh+p];if(v==big||v==small)proposed[z*wh+p]=sm[z*wh+p]>=cutoff?big:0;}
            }
            if(count(proposed,small)>0){rec.put("decision","DEFER_SATELLITE_OUTSIDE_END");continue;}
            Components cc=components(proposed,rw,rh,nz,big);int[] coreVotes=new int[cc.n+1];
            for(int p=0;p<wh;p++)if(a[ref*wh+p]==big)coreVotes[cc.a[ref*wh+p]]++;
            int chosen=0;for(int k=1;k<coreVotes.length;k++)if(coreVotes[k]>0&&(chosen==0||coreVotes[k]>coreVotes[chosen]))chosen=k;
            if(chosen==0){rec.put("decision","DEFER_NO_CONNECTED_CORE");continue;}
            int supported=0,connected=0;for(int p=0;p<a.length;p++)if(a[p]==small&&proposed[p]==big){supported++;if(cc.a[p]==chosen)connected++;}
            if(supported>0&&(double)connected/supported<.90){rec.put("decision","DEFER_DISCONNECTED_SIGNAL");continue;}
            for(int p=0;p<a.length;p++)if(proposed[p]==big&&cc.a[p]!=chosen)proposed[p]=0;
            int retained=0,retainedSmall=0,changes=0;for(int p=0;p<a.length;p++){if(a[p]==big&&proposed[p]==big)retained++;if(a[p]==small&&proposed[p]==big)retainedSmall++;if(a[p]!=proposed[p])changes++;}
            rec.put("retained_parent_fraction",(double)retained/boxes[big].n);
            if(retained<.95*boxes[big].n){rec.put("decision","DEFER_PARENT_LOSS");continue;}
            pasteChanges(out,a,proposed,w,h,nz,x0,y0,rw,rh);used.add(small);used.add(big);
            rec.put("retained_satellite_voxels",retainedSmall);rec.put("decision","APPLY");rec.put("reference_Z",ref+1);rec.put("contrast",contrast);rec.put("changed_voxels",changes);rec.put("parent_voxels",count(proposed,big));idMap.put(""+small,retainedSmall>0?big:0);
        }
        return new Result(out,map("candidates",audit,"id_map",idMap));
    }

    public static Result repair(float[] raw,int[] labels,int[] high,int w,int h,int nz,double sz,double sy,double sx){
        int n=size(w,h,nz);if(raw.length!=n||labels.length!=n||high.length!=n)throw new IllegalArgumentException("Equal ZYX dimensions required");
        for(double s:new double[]{sz,sy,sx})if(!(s>0)||!Double.isFinite(s))throw new IllegalArgumentException("Positive finite scale required");
        for(int p=0;p<n;p++)if(!Float.isFinite(raw[p])||labels[p]<0||labels[p]>65535||high[p]<0||high[p]>65535)throw new IllegalArgumentException("Invalid pixels or label IDs");
        Result terminal=terminal(raw,labels,high,w,h,nz,sz,sy,sx),caps=caps(raw,terminal.labels,w,h,nz,sz,sy,sx);
        int changed=0;Set<Integer> changedIds=new TreeSet<Integer>();for(int p=0;p<n;p++)if(labels[p]!=caps.labels[p]){changed++;if(labels[p]>0)changedIds.add(labels[p]);if(labels[p]==0&&caps.labels[p]>0)throw new IllegalStateException("Unexpected foreground growth");}
        Map<String,Object> options=map("max_satellite_volume_ratio",.35,"min_projection_coverage",.70,"stable_area_fraction",.65,"core_um",CORE,"background_um",BG,"smooth_um",SMOOTH,"contrast_fraction",.25,"min_parent_retained_fraction",.95,"min_connected_signal_fraction",.90);
        return new Result(caps.labels,map("version","2.1.0","engine","JAVA_NATIVE_TERMINAL_CAP_V1","source_engine_version","1.0.15","terminal",terminal.audit,"caps",caps.audit.get("candidates"),"id_map",caps.audit.get("id_map"),"cap_options",options,"changed_ids",changedIds,"total_changed_voxels",changed));
    }
    public static ImagePlus apply(ImagePlus raw,ImagePlus labels,ImagePlus high,String folder) throws Exception {
        int w=raw.getWidth(),h=raw.getHeight(),nz=raw.getStackSize(),N=size(w,h,nz),wh=w*h;
        if(raw.getNChannels()!=1||raw.getNFrames()!=1||labels.getWidth()!=w||labels.getHeight()!=h||labels.getStackSize()!=nz||high.getWidth()!=w||high.getHeight()!=h||high.getStackSize()!=nz)throw new IllegalArgumentException("Equal single-channel ZYX images required");
        float[] intensity=new float[N];int[] base=new int[N],support=new int[N];
        for(int z=0;z<nz;z++)for(int p=0;p<wh;p++){int q=z*wh+p;intensity[q]=raw.getStack().getProcessor(z+1).getf(p);float a=labels.getStack().getProcessor(z+1).getf(p),b=high.getStack().getProcessor(z+1).getf(p);if(a!=(int)a||b!=(int)b)throw new IllegalArgumentException("Integer label input required");base[q]=(int)a;support[q]=(int)b;}
        Result r=repair(intensity,base,support,w,h,nz,raw.getCalibration().pixelDepth,raw.getCalibration().pixelHeight,raw.getCalibration().pixelWidth);
        ImageStack stack=new ImageStack(w,h);for(int z=0;z<nz;z++){short[] a=new short[wh];for(int p=0;p<wh;p++)a[p]=(short)r.labels[z*wh+p];stack.addSlice(new ShortProcessor(w,h,a,null));}
        ImagePlus out=new ImagePlus("SL3D_Native_Repaired",stack);out.setCalibration(raw.getCalibration().copy());
        Files.write(Paths.get(folder,"SL3D_Repair_Review.json"),(json(r.audit)+"\n").getBytes(StandardCharsets.UTF_8));return out;
    }
    public static String json(Object value){
        if(value==null)return "null";if(value instanceof Number){double v=((Number)value).doubleValue();return Double.isFinite(v)?value.toString():"null";}if(value instanceof Boolean)return value.toString();
        if(value instanceof Map){StringBuilder s=new StringBuilder("{");boolean comma=false;for(Object k:((Map<?,?>)value).keySet()){if(comma)s.append(',');comma=true;s.append(json(String.valueOf(k))).append(':').append(json(((Map<?,?>)value).get(k)));}return s.append('}').toString();}
        if(value instanceof Iterable){StringBuilder s=new StringBuilder("[");boolean comma=false;for(Object v:(Iterable<?>)value){if(comma)s.append(',');comma=true;s.append(json(v));}return s.append(']').toString();}
        String s=value.toString().replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t");return "\""+s+"\"";
    }
}
