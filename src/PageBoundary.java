package ink.scan;

import java.util.Arrays;

/** Last check on the upright still, before applying the user's edits. */
final class PageBoundary {
    private PageBoundary(){}

    static float[] check(byte[] y,int w,int h,float[] q){
        if(y==null||w<160||h<160||y.length/w<h)return q;
        if(q!=null&&!continues(y,w,h,q))return q;
        // A partial view of a book can have no visible top or bottom edge.
        // Only use a fold when unambiguous. Do not cut both sides of a spread.
        float[] left=fold(y,w,h,false),right=fold(y,w,h,true);
        if((left==null)==(right==null))return null;
        if(left!=null)return new float[]{left[0],0,1,0,1,1,left[1],1};
        return new float[]{0,0,1-right[0],0,1-right[1],1,0,1};
    }

    // A clean, smaller sheet against a contrasting desk is legitimate.
    // Only override a close-up when an apparent edge cuts through paper.
    static float[] protect(byte[] y,int w,int h,float[] q){
        if(q==null||w<160||h<160||y==null||y.length/w<h)return q;
        double area=0;
        for(int a=0;a<8;a+=2){
            int b=(a+2)%8;
            area+=(q[a]*q[b+1]-q[b]*q[a+1])*.5;
        }
        if(area>=.80)return q;
        int reach=Math.max(4,Math.min(w,h)/50);
        int[] in=new int[reach],out=new int[reach];
        float[] padded=q.clone();
        for(int a=0;a<8;a+=2){
            int b=(a+2)%8;
            double dx=(q[b]-q[a])*w,dy=(q[b+1]-q[a+1])*h;
            double len=Math.max(1,Math.hypot(dx,dy)),nx=-dy/len,ny=dx/len;
            int shared=0;
            for(int j=0;j<40;j++){
                double t=.07+.86*(j+.5)/40,cx=q[a]*w+t*dx,cy=q[a+1]*h+t*dy;
                int count=0;
                for(int k=2;k<=reach;k++){
                    int x=(int)(cx+nx*k),z=(int)(cy+ny*k),u=(int)(cx-nx*k),v=(int)(cy-ny*k);
                    if(x<0||u<0||z<0||v<0||x>=w||u>=w||z>=h||v>=h)break;
                    in[count]=y[z*w+x]&255;out[count++]=y[v*w+u]&255;
                }
                if(count<reach*3/4)continue;
                Arrays.sort(in,0,count);Arrays.sort(out,0,count);
                int l=in[count*4/5],r=out[count*4/5];
                if(l>70&&r>70&&Math.abs(l-r)<=24)shared++;
            }
            if(area<.72433&&shared>=26)return ScanPlan.full();
            // Retain a thin printed strip near a weak binding edge.
            if(area>=.72433&&shared>=14&&Math.abs(ny)<.12){
                for(int k:new int[]{a,b})
                    padded[k]=Math.max(0,Math.min(1,(float)(q[k]-nx*reach/w)));
            }
        }
        return ScanPlan.valid(padded)?padded:q;
    }

    // Compare bright quantiles instead of individual samples. Dark writing on
    // either side can otherwise masquerade as a boundary in a close-up.
    static boolean continues(byte[] y,int w,int h,float[] q){
        int unit=Math.max(3,Math.min(w,h)/96);
        int[] inside=new int[25],outside=new int[25];
        for(int side=0;side<4;side++){
            int i=2*side,j=(i+2)%8;
            double dx=(q[j]-q[i])*w,dy=(q[j+1]-q[i+1])*h;
            double len=Math.max(1,Math.hypot(dx,dy)),nx=-dy/len,ny=dx/len;
            int same=0,text=0,both=0;
            for(int s=0;s<20;s++){
                double t=.07+.86*(s+.5)/20;
                double cx=q[i]*w+t*dx,cy=q[i+1]*h+t*dy;
                int n=0;
                for(int a=-2;a<=2;a++)for(int b=1;b<=5;b++){
                    double x=cx+a*ny*unit*.65,z=cy-a*nx*unit*.65;
                    int x1=(int)(x+nx*b*unit),x2=(int)(x-nx*b*unit);
                    int y1=(int)(z+ny*b*unit),y2=(int)(z-ny*b*unit);
                    if(Math.min(x1,x2)<0||Math.max(x1,x2)>=w||Math.min(y1,y2)<0||Math.max(y1,y2)>=h)continue;
                    inside[n]=y[y1*w+x1]&255;outside[n++]=y[y2*w+x2]&255;
                }
                if(n<15)continue;
                Arrays.sort(inside,0,n);Arrays.sort(outside,0,n);
                int in=inside[n*4/5],out=outside[n*4/5];
                if(in<101||out<101||Math.abs(in-out)>Math.max(18,in/8))continue;
                same++;
                if(out-outside[1]>=32){
                    text++;
                    if(in-inside[1]>=32)both++;
                }
            }
            if(same>=12&&text>=6&&both>=3||same>=17&&text>=4&&both>=2)return true;
        }
        return false;
    }

    // Follow the outer shoulder of the binding. Reject printed rules whose
    // two shoulders immediately return to the same bright paper.
    private static float[] fold(byte[] y,int w,int h,boolean right){
        if(w<320||h<400||w>h*1.25)return null;
        int step=Math.max(3,w/100),limit=w*15/100;
        int[] row=new int[limit+4*step+1],v=new int[32],pos=new int[16];
        int count=0;
        for(int s=0;s<16;s++){
            for(int x=0;x<row.length;x++){
                int col=right?w-1-x:x;
                for(int k=0;k<32;k++){
                    int yy=(int)(h*(.04+.92*(s+(k+.5)/32)/16));
                    v[k]=y[yy*w+col]&255;
                }
                Arrays.sort(v);row[x]=v[20];
            }
            int best=16;
            for(int x=3*step;x<limit;x++){
                int drop=row[x-step]-row[x];
                if(drop<=best||row[x-step]<55)continue;
                if(Math.abs(row[x-2*step]-row[x+2*step])<13&&
                   Math.abs(row[x-2*step]-row[x+4*step])<16)continue;
                best=drop;pos[s]=x;
            }
            if(pos[s]!=0)count++;
        }
        if(count<12)return null;
        int best=0;
        double top=0,delta=0;
        for(int i=0;i<7;i++)if(pos[i]>0)for(int j=i+8;j<16;j++)if(pos[j]>0){
            double slope=(pos[j]-pos[i])/(double)(j-i);
            double bias=pos[i]-i*slope;
            if(Math.abs(slope)*16>w*.06)continue;
            int n=0;
            double u=0,z=0,uu=0,uz=0;
            for(int k=0;k<16;k++)if(pos[k]>0&&Math.abs(pos[k]-bias-k*slope)<=w*.006){
                double t=.04+.92*(k+.5)/16;
                n++;u+=t;z+=pos[k];uu+=t*t;uz+=t*pos[k];
            }
            if(n>=12&&n>best){
                best=n;
                delta=(n*uz-u*z)/(n*uu-u*u);
                top=(z-u*delta)/n;
            }
        }
        if(best<12||Math.min(top,top+delta)<w*.025||Math.max(top,top+delta)>w*.16)return null;
        // Leave some paper inside the binding. Tighten only within a clear margin.
        double pad=w*.004;
        return new float[]{(float)((top+pad)/w),(float)((top+delta+pad)/w)};
    }
}
