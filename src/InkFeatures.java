package ink.scan;

import java.util.*;

/** Contrast-independent unsigned gradient histograms and ink density. */
final class InkFeatures {
    static final int N=4*4*9+2;
    static float[] describe(byte[] ink,int w,int h) {
        float[] f=new float[N];
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
            int k=y*w+x;
            int dx=(x+1==w?0:ink[k+1])-(x==0?0:ink[k-1]);
            int dy=(y+1==h?0:ink[k+w])-(y==0?0:ink[k-w]);
            if(dx==0&&dy==0&&ink[k]==0)continue;
            int dir=dx==0?4:dy==0?0:dx==dy?2:6;
            double u=(x+.5)*4/w-.5,v=(y+.5)*4/h-.5;
            int l=(int)Math.floor(u),t=(int)Math.floor(v);
            for(int j=Math.max(0,t);j<=Math.min(3,t+1);j++)
                for(int i=Math.max(0,l);i<=Math.min(3,l+1);i++){
                    int offset=(j*4+i)*9;
                    float a=(float)((1-Math.abs(i-u))*(1-Math.abs(j-v)));
                    if(dx!=0||dy!=0)f[offset+dir]+=a;
                    f[offset+8]+=ink[k]*a;
                }
        }
        float total=0,area=0;
        for(int i=0;i<N-2;i++)if(i%9==8)area+=f[i];else total+=f[i];
        for(int i=0;i<N-2;i++)f[i]=(float)Math.sqrt(f[i]/(i%9==8?area+1:total+1));
        f[N-2]=(float)Math.log((double)w/h)*.32f;
        f[N-1]=area/(w*h);
        return f;
    }
}
