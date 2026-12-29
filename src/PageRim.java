package ink.scan;

import java.util.Arrays;

/** A close sheet can leave the viewfinder before its bottom edge.
 * Require paired, continuous side edges, shadow and a bright continuation
 * at the open end. Never use a ruled line as the missing edge. */
final class PageRim {
    private static int margin(byte[] y,int p,int stride,int size){
        int r=Math.max(2,size/150),peak=33,at=0;
        for(int x=r*2;x<size/5;x+=Math.max(1,r/2)){
            int i=p+x*stride,k=r*stride;
            int outside=Math.max(y[i-k]&255,y[i-2*k]&255);
            int inside=Math.min(y[i+k]&255,y[i+2*k]&255);
            int s=inside-outside;
            if(outside<85&&inside>=64&&s>peak){peak=s;at=x;}
        }
        return at;
    }
    private static int middle(byte[] y,int p,int step,int size){
        int total=0;
        for(int i=3;i<=9;i++)total+=y[p+(i*size/12)*step]&255;
        return total/7;
    }
    private static float[] open(byte[] y,int w,int h,int turn){
        int width=turn%2==0?w:h,height=turn%2==0?h:w;
        int step=turn==0?1:turn==1?-w:turn==2?-1:w;
        int down=turn==0?w:turn==1?1:turn==2?-w:-1;
        int origin=turn==0?0:turn==1?(h-1)*w:turn==2?w*h-1:w-1;
        int bright=0;
        for(int i=0;i<8;i++)if(middle(y,origin+((95-4*i)*height/100)*down,step,width)>114)bright++;
        if(bright<5)return null;
        int[] ls=new int[24],rs=new int[24];
        int count=0,first=0,shade=0;
        for(int i=0;i<24;i++){
            int p=origin+((i*2+1)*height/100)*down;
            int l=margin(y,p,step,width),r=margin(y,p+(width-1)*step,-step,width);
            if(l==0||r==0||l+r>width*.26)continue;
            int v=middle(y,p,step,width);
            if(v<50)continue;
            if(count==0)first=i;
            if(v<120)shade++;
            ls[count]=l;rs[count++]=r;
        }
        if(first>8||count<7||shade<5)return null;
        Arrays.sort(ls,0,count);Arrays.sort(rs,0,count);
        int n=count/3;
        if(ls[count-1-n]-ls[n]>width*.042||rs[count-1-n]-rs[n]>width*.042)return null;
        // Allow bowed sides to run out to either corner. Cleanup follows
        // the actual contour on the rectified copy.
        float a=Math.max(0,ls[n]/(float)width-.025f),b=Math.max(0,rs[n]/(float)width-.025f);
        float t=Math.max(0,(2*first-2)/100f);
        if(a+b+t<.005f)return null;
        float[] src={a,t,1-b,t,1,1,0,1},q=new float[8];
        for(int j=0;j<4;j++){
            int i=(j-turn+4)%4*2;
            float u=src[2*j],v=src[2*j+1];
            q[i]=turn==0?u:turn==1?v:turn==2?1-u:1-v;
            q[i+1]=turn==0?v:turn==1?1-u:turn==2?1-v:u;
        }
        return q;
    }
    static float[] find(byte[] y,int w,int h){
        for(int t=0;t<4;t++){
            float[] q=open(y,w,h,t);
            if(q!=null)return q;
        }
        return null;
    }
}
