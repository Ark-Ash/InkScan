package ink.scan;

import java.util.Arrays;

/** Local text baselines for photographed pages. Coordinates use original page pixels. */
final class Reading {
    private Reading(){}

    // A dark illustrated header can dominate threshold selection in OCR.
    static boolean photoHeader(byte[] gray,int width,int height){
        if(width<220||height<220)return false;
        int dark=0,total=width*(height/3);
        for(int i=0;i<total;i++)if((gray[i]&255)<120)dark++;
        return dark>total*.4;
    }

    static double[] slopes(byte[] gray,int width,int height){
        double[] result=new double[3];
        if(width<220||height<220||height>width*3||width>height*3)return result;
        int w=Math.min(width,780),h=(int)Math.round(height*(double)w/width);
        byte[] a=new byte[w*h],max=new byte[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int sum=0,n=0;
            for(int j=y*height/h;j<(y+1)*height/h;j++)
                for(int i=x*width/w;i<(x+1)*width/w;i++){sum+=gray[j*width+i]&255;n++;}
            a[y*w+x]=(byte)((sum+n/2)/n);
        }
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int high=0;
            for(int j=Math.max(0,y-4);j<=Math.min(h-1,y+4);j++)high=Math.max(high,a[j*w+x]&255);
            max[y*w+x]=(byte)high;
        }
        int[] points=new int[Math.min(w*h,160000)];
        int size=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int low=255;
            for(int j=Math.max(0,y-4);j<=Math.min(h-1,y+4);j++)low=Math.min(low,max[j*w+x]&255);
            if(low-(a[y*w+x]&255)<=75)continue;
            if(size==points.length)return result;
            points[size++]=y*w+x;
        }
        if(size<300)return result;
        int[] bins=new int[h+200],shift=new int[w];
        double[] best=new double[3],flat=new double[3];
        for(int k=-60;k<=60;k++){
            double s=k/400.0;
            Arrays.fill(bins,0);
            for(int x=0;x<w;x++)shift[x]=(int)Math.round((w*.5-x)*s);
            for(int i=0;i<size;i++){
                int pos=points[i],z=100+pos/w+shift[pos%w];
                if(bins[z]<w*2/3)bins[z]++;
            }
            for(int band=0;band<3;band++){
                double score=0;
                for(int j=100+h*band/3;j<100+h*(band+1)/3;j++){
                    int n=bins[j-1]+3*bins[j]+bins[j+1];score+=n*n;
                }
                if(k==0)flat[band]=score;
                if(score>best[band]){best[band]=score;result[band]=s;}
            }
        }
        for(int j=0;j<3;j++)if(best[j]<flat[j]*1.04||flat[j]<50000)result[j]=0;
        return result;
    }

    static double at(double[] s,double v){
        double f=Math.max(0,Math.min(2,3*v-.5));
        return f<=1?s[0]+f*(s[1]-s[0]):s[1]+(f-1)*(s[2]-s[1]);
    }

    static int shift(double[] s,int w,int h,int x,int y){
        return (int)Math.round(at(s,(double)y/h)*(x-w*.5));
    }

    // Resample a separate, disposable OCR plane. The saved colour JPEG stays untouched.
    static byte[] align(byte[] a,int w,int h,double[] s){
        byte[] dst=new byte[a.length];
        for(int y=0;y<h;y++){
            double slope=at(s,(double)y/h);
            for(int x=0;x<w;x++){
                double t=y+slope*(x-w*.5);
                int j=Math.min(h-2,Math.max(0,(int)t));
                int p=j*w+x;
                dst[y*w+x]=t<0||t>h-1?(byte)255:
                    (byte)Math.round((1-(t-j))*(a[p]&255)+(t-j)*(a[p+w]&255));
            }
        }
        return dst;
    }
}
