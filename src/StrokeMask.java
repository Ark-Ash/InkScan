package ink.scan;

import java.io.*;


/** Scores connected ink on a bounded preview. Only the accepted mask is resampled for export. */
final class StrokeMask {
    static final int SIDE=1600;
    final int w,h;
    final byte[] scores;
    int ink,likely;
    private final int[] paper;
    private final int cols;
    private static final int CELL=18;
    private static int gray(int c){return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;}
    private static int mix(int a,int b,int f){
        int u=256-f;
        return 0xff000000|(((a&0xff00ff)*u+(b&0xff00ff)*f)>>>8&0xff00ff)
                |(((a&0xff00)*u+(b&0xff00)*f)>>>8&0xff00);
    }
    private int background(int x,int y){
        int col=x/CELL,row=y/CELL,p=row*cols+col;
        int u=(x%CELL)*256/CELL,v=(y%CELL)*256/CELL;
        return mix(mix(paper[p],paper[p+1],u),mix(paper[p+cols],paper[p+cols+1],u),v);
    }
    interface Samples {void add(int x,int y,int area,float[] features,int[] indices);}
    StrokeMask(int[] pixels,int w,int h,InputStream weights)throws IOException{
        this(pixels,w,h,new Forest(weights),null);
    }
    StrokeMask(int[] pixels,int w,int h,Forest forest,Samples collect){
        this.w=w;this.h=h;
        cols=w/CELL+2;
        paper=new int[cols*(h/CELL+2)];
        for(int j=0;j<paper.length;j++){
            int cx=j%cols*CELL,cy=j/cols*CELL;
            int x0=Math.max(0,cx-21),x1=Math.min(w,cx+22),y0=Math.max(0,cy-21),y1=Math.min(h,cy+22);
            int level=0;
            for(int y=y0;y<y1;y+=3)for(int x=x0;x<x1;x+=3)level=Math.max(level,gray(pixels[y*w+x]));
            int r=0,g=0,b=0,n=0;
            for(int y=y0;y<y1;y+=2)for(int x=x0;x<x1;x+=2){
                int c=pixels[y*w+x];if(gray(c)<level-19)continue;
                r+=c>>16&255;g+=c>>8&255;b+=c&255;n++;
            }
            paper[j]=n==0?-1:0xff000000|(r/n<<16)|(g/n<<8)|b/n;
        }
        int size=w*h;
        byte[] mask=new byte[size],diff=new byte[size];scores=new byte[size];
        for(int y=0,i=0;y<h;y++)for(int x=0;x<w;x++,i++){
            int bg=gray(background(x,y)),d=Math.max(0,bg-gray(pixels[i]));
            diff[i]=(byte)d;
            if(d>43&&bg>122)mask[i]=1;
        }
        int[] queue=new int[size];
        float[] features=new float[48];
        for(int i=0;i<size;i++){
            if(mask[i]!=1)continue;
            int n=1,l=i%w,r=l,t=i/w,b=t;queue[0]=i;mask[i]=2;
            for(int k=0;k<n;k++){
                int q=queue[k],x=q%w,y=q/w;
                l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);b=Math.max(b,y);
                for(int j=Math.max(0,y-1);j<=Math.min(h-1,y+1);j++){
                    int end=j*w+Math.min(w-1,x+1);
                    for(int z=j*w+Math.max(0,x-1);z<=end;z++)
                        if(mask[z]==1){mask[z]=2;queue[n++]=z;}
                }
            }
            if(n<2||n>5200||r-l>150||b-t>140||r-l>55&&b-t<6||b-t>55&&r-l<5)continue;
            int x=(l+r)/2,y=(t+b)/2;
            features[0]=r-l+1;features[1]=b-t+1;features[2]=n;
            features[3]=n/(features[0]*features[1]);
            int edges=0,diagonal=0,level=0,span=0;
            for(int j=0;j<n;j++){
                int q=queue[j],c=pixels[q];
                level+=diff[q]&255;
                span+=Math.max(c>>16&255,Math.max(c>>8&255,c&255))-Math.min(c>>16&255,Math.min(c>>8&255,c&255));
                if(q>=w+1&&q<size-w-1){
                    if(mask[q-1]==0)edges++;
                    if(mask[q-w]==0)edges++;
                    if(mask[q-w-1]==0)diagonal++;
                    if(mask[q-w+1]==0)diagonal++;
                }
            }
            features[4]=(float)edges/n;features[5]=(float)diagonal/n;
            features[6]=(float)level/n;features[7]=(float)span/n;
            context(features,8,mask,x,y,14,12);
            context(features,18,mask,x,y,41,23);
            context(features,28,mask,x,y,68,45);
            // Printed characters often share the same baseline with both neighbours.
            int same=0,above=0,below=0,tops=0,feet=0,dark=0,min=255,max=0;
            for(int col=Math.max(0,l-80);col<=Math.min(w-1,r+80);col++){
                if(col>=l&&col<=r)continue;
                for(int j=Math.max(0,t-5);j<=Math.min(h-1,b+5);j++){
                    if(mask[j*w+col]==0)continue;
                    if(j<t)above++;else if(j>b)below++;else same++;
                    if(Math.abs(j-t)<=1)tops++;
                    if(Math.abs(j-b)<=1)feet++;
                }
            }
            for(int j=0;j<n;j++){
                int v=gray(pixels[queue[j]]);
                if(v<65)dark++;
                min=Math.min(min,v);max=Math.max(max,v);
            }
            features[38]=same/(b-t+1f);features[39]=above;features[40]=below;
            features[41]=tops;features[42]=feet;features[43]=same/(above+below+1f);
            features[44]=feet/(1f+below);features[45]=(float)dark/n;
            features[46]=min;features[47]=max;
            if(collect!=null)collect.add(x,y,n,features,queue);
            if(forest==null)continue;
            int probability=forest.score(features);
            ink+=n;
            if(probability>=60)likely+=n;
            for(int j=0;j<n;j++)scores[queue[j]]=(byte)probability;
        }
        // Include antialiased fringes, never flood across another, protected stroke.
        for(int y=2,i=w*2+2;y<h-2;y++,i+=4)for(int x=2;x<w-2;x++,i++){
            if(mask[i]!=0)continue;
            int reach=(diff[i]&255)>13?2:1,best=0;
            for(int dy=-reach;dy<=reach;dy++)for(int dx=-reach;dx<=reach;dx++){
                int k=i+dy*w+dx;
                if(mask[k]!=0)best=Math.max(best,scores[k]&255);
            }
            scores[i]=(byte)best;
        }
    }
    private void context(float[] f,int i,byte[] m,int cx,int cy,int rx,int ry){
        int left=Math.max(1,cx-rx),right=Math.min(w-1,cx+rx);
        int top=Math.max(1,cy-ry),bottom=Math.min(h-1,cy+ry);
        int count=0,along=0,down=0,empty=0,peak=0,changes=0,last=0,runs=0,longest=0,corner=0;
        for(int y=top;y<bottom;y++){
            int hits=0,length=0;
            for(int k=y*w+left,end=y*w+right;k<end;k++){
                if(m[k]==0){length=0;continue;}
                hits++;length++;longest=Math.max(length,longest);
                if(m[k-1]==0)along++;
                if(m[k-w]==0)down++;
                if(m[k-1]==0&&m[k-w]==0)corner++;
            }
            if(hits==0)empty++;
            if(last==0&&hits!=0)runs++;
            changes+=Math.abs(hits-last);last=hits;
            peak=Math.max(peak,hits);count+=hits;
        }
        float area=Math.max(1,(right-left)*(bottom-top)),total=Math.max(1,count);
        f[i]=count/area;f[i+1]=along/total;f[i+2]=down/total;f[i+3]=empty;f[i+4]=peak;
        f[i+5]=changes/total;f[i+6]=runs;f[i+7]=longest;f[i+8]=corner/total;f[i+9]=peak/total;
    }
    static final class Forest{
        final byte[] feature,probability;
        final int[] right,roots;
        final float[] split;
        Forest(InputStream stream)throws IOException{
            DataInputStream in=new DataInputStream(new BufferedInputStream(stream));
            int size=in.readInt();roots=new int[in.readInt()];
            feature=new byte[size];probability=new byte[size];right=new int[size];split=new float[size];
            for(int j=0;j<roots.length;j++)roots[j]=in.readInt();
            for(int i=0;i<size;i++){
                feature[i]=in.readByte();probability[i]=in.readByte();
                right[i]=in.readInt();split[i]=in.readFloat();
            }
        }
        int score(float[] f){
            int sum=0;
            for(int i:roots){
                while(feature[i]>=0)i=f[feature[i]]<=split[i]?i+1:right[i];
                sum+=probability[i];
            }
            return (sum+roots.length/2)/roots.length;
        }
    }
    int[] clean(int[] pixels,int width,int height,int cutoff,byte[] manual){
        int[] out=pixels.clone();
        apply(out,width,height,0,height,cutoff,manual);
        return out;
    }
    // Stripe export bounds temporary storage, even for the largest scans.
    void apply(int[] out,int width,int height,int first,int count,int cutoff,byte[] manual){
        for(int y=first,q=0;y<first+count;y++){
            int row=y*h/height;
            for(int x=0;x<width;x++,q++){
                int col=x*w/width,k=row*w+col;
                int override=manual==null?0:manual[k];
                if(override>0||override==0&&(scores[k]&255)>=cutoff)out[q]=background(col,row);
            }
        }

    }
}
