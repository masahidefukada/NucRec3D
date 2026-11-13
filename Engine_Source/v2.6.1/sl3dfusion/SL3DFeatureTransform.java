package sl3dfusion;
import java.util.*;
/** Maurer feature transform, arithmetic and ties matched to scipy.ndimage's BSD-licensed ni_morphology.c. */
public final class SL3DFeatureTransform {
 public static int[] nearest(int[] seeds,int w,int h,int z,double[] sampling){
  int n=seeds.length,wh=w*h;int[] owner=new int[n];for(int i=0;i<n;i++)owner[i]=seeds[i]>0?i:-1;int m=Math.max(w,Math.max(h,z));int[][] f=new int[m][3];int[] originals=new int[m],g=new int[m];
  for(int d=0;d<3;d++){int len=d==0?z:d==1?h:w,stride=d==0?wh:d==1?w:1,lines=n/len;
   for(int line=0;line<lines;line++){int base=d==0?line:d==1?line/w*wh+line%w:line*w;int[] coor={base/wh,base/w%h,base%w};for(int i=0;i<len;i++){int p=owner[base+i*stride];originals[i]=p;if(p>=0){f[i][0]=p/wh;f[i][1]=p/w%h;f[i][2]=p%w;}else f[i][0]=-1;}int l=-1;
    for(int i=0;i<len;i++){if(f[i][0]<0)continue;double fd=f[i][d],wr=0;for(int j=0;j<3;j++)if(j!=d){double t=(f[i][j]-coor[j])*sampling[j];wr+=t*t;}
     while(l>=1){int i1=g[l],i2=g[l-1];double a=(f[i1][d]-f[i2][d])*sampling[d],b=(fd-f[i1][d])*sampling[d],c=a+b,ur=0,vr=0;for(int j=0;j<3;j++)if(j!=d){double tu=(f[i2][j]-coor[j])*sampling[j],tv=(f[i1][j]-coor[j])*sampling[j];ur+=tu*tu;vr+=tv*tv;}if(c*vr-b*ur-a*wr-a*b*c<=0)break;l--;}
     g[++l]=i;
    }
    int max=l;if(max<0)continue;l=0;for(int i=0;i<len;i++){double delta1=0;for(int j=0;j<3;j++){double t=(f[g[l]][j]-(j==d?i:coor[j]))*sampling[j];delta1+=t*t;}while(l<max){double delta2=0;for(int j=0;j<3;j++){double t=(f[g[l+1]][j]-(j==d?i:coor[j]))*sampling[j];delta2+=t*t;}if(delta1<=delta2)break;delta1=delta2;l++;}owner[base+i*stride]=originals[g[l]];}
   }
  }
  int[] out=new int[n];for(int i=0;i<n;i++)out[i]=owner[i]>=0?seeds[owner[i]]:0;return out;
 }
}
