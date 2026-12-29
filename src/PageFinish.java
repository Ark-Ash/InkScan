package ink.scan;

import java.util.Arrays;

/** Last pass on rectified paper. Only extends the mask, never the crop.
 * Coordinates stay in the measured image until PageFit maps the outline. */
final class PageFinish {
    private static final int N=512;

    // Reject thin strokes and smooth shadow gradients. The brighter
    // plateau has to persist on the paper side of the transition.
    private static int boundary(int[] g,int p,int step,int size,int limit,int low,int threshold){
        int gap=Math.max(2,size/260),k=step*gap,score=threshold,at=0;
        for(int d=gap;d<limit;d++){
            int x=p+step*d;
            int out=Math.max(g[x-k],g[x-step*Math.min(2*gap,d)]);
            int in=Math.min(g[x+k],Math.min(g[x+2*k],g[x+3*k]));
            if(in<low||in-out<=score)continue;
            int contrast=Math.min(in-out,Math.max(0,g[x+step]-g[x-step])*2+8);
            if(contrast>score){score=contrast;at=d;}
        }
        return at;
    }
    private static int[] track(int[] g,int origin,int along,int inward,int n,int size,int limit){
        int[] raw=new int[n],smooth=new int[n],near=new int[9];
        for(int i=0;i<n;i++)
            raw[i]=boundary(g,origin+i*along,inward,size,limit,62,18);
        for(int i=0;i<n;i++){
            int count=0;
            for(int j=Math.max(0,i-4);j<=Math.min(n-1,i+4);j++)if(raw[j]>0)near[count++]=raw[j];
            if(count<4)continue;
            Arrays.sort(near,0,count);
            if(near[count*3/4]-near[count/4]<=Math.max(3,size/145))smooth[i]=near[count/2];
        }
        int kept=0;
        for(int i=0;i<n;){
            if(smooth[i]==0){i++;continue;}
            int last=i;
            for(int j=i+1;j<n&&j<=last+n/35;j++){
                if(smooth[j]==0||Math.abs(smooth[j]-smooth[last])>size/120+(j-last)/3)continue;
                for(int t=last+1;t<j;t++)smooth[t]=smooth[last]+(smooth[j]-smooth[last])*(t-last)/(j-last);
                last=j;
            }
            if(last-i<n/9)Arrays.fill(smooth,i,last+1,0);
            else kept+=last-i+1;
            i=last+1;
        }
        if(kept<n/7)return null;
        // A printed vertical rule may have the same contrast but the
        // outer strip of a page will be darker along much of the run.
        int total=0,attached=0;
        for(int i=0;i<n;i++)if(smooth[i]>0){
            int p=origin+i*along;
            if(g[p]+15<g[p+(smooth[i]+size/55)*inward])attached++;
            total++;
        }
        if(attached*2<total)return null;
        int reach=n/25;
        for(int i=0;i<n;i++)if(smooth[i]>0){
            if(i<reach)Arrays.fill(smooth,0,i,smooth[i]);
            break;
        }
        for(int i=n-1;i>=0;i--)if(smooth[i]>0){
            if(i>=n-reach)Arrays.fill(smooth,i+1,n,smooth[i]);
            break;
        }
        // Continue a confirmed edge through the shallow (sub-gap)
        // transition where the sheet just touches the image boundary.
        for(int dir:new int[]{1,-1}){
            int len=0;
            for(int j=1;j<n;j++){
                int i=dir==1?j:n-1-j;
                if(smooth[i]>0){len=0;continue;}
                if(++len>n/12||smooth[i-dir]==0||smooth[i-dir]>size/80)continue;
                int p=origin+i*along;
                if(g[p]+19<g[p+(size/100)*inward])smooth[i]=Math.max(1,size/300);
            }
        }
        // Follow a narrow bright reflection on a cable up to the
        // steady paper plateau. Limit this adjustment to a few pixels.
        for(int i=1;i<n-1;i++)if(smooth[i]>0){
            int p=origin+i*along,reachIn=Math.max(3,size/120);
            int inside=g[p+(smooth[i]+reachIn*2)*inward];
            int stop=Math.min(limit,smooth[i]+reachIn);
            for(int j=smooth[i];j<stop;j++){
                if(g[p+j*inward]+25<inside&&g[p+j*inward-along]+20<inside&&g[p+j*inward+along]+20<inside){
                    smooth[i]=j+1;
                }
            }
        }
        return smooth;
    }
    // Consensus line spanning both frame boundaries, with paper on the
    // inside and a darker, continuous background reaching the corner.
    private static float[] diagonal(int[] g,int origin,int along,int inward,int n,int size){
        int m=n*45/100,step=Math.max(1,m/80),tol=Math.max(3,size/180);
        int[] d=new int[m];int count=0;
        for(int i=0;i<m;i+=step){
            d[i]=boundary(g,origin+i*along,inward,size,size*46/100,135,23);
            if(d[i]>0)count++;
        }
        if(count*step<n/10)return null;
        int best=0;
        double slope=0,intercept=0;
        for(int i=0;i<m/3;i+=step)if(d[i]>0){
            for(int j=i+step*Math.max(1,n/(12*step));j<m;j+=step)if(d[j]>0){
                double a=(d[j]-d[i])/(double)(j-i),b=d[i]-a*i;
                if(a>-.31||a<-2.1||b<size*.10||b>size*.46||-b/a>m||-b/a<n*.11)continue;
                int hits=0;
                for(int k=0;k<m;k+=step)if(d[k]!=0&&Math.abs(d[k]-a*k-b)<tol)hits++;
                if(hits>best&&hits*step>.70*(-b/a)){best=hits;slope=a;intercept=b;}
            }
        }
        if(best<8)return null;
        double xx=0,x=0,y=0,xy=0;
        int shaded=0;
        for(int i=0;i<m;i+=step){
            if(d[i]==0||Math.abs(d[i]-slope*i-intercept)>=tol)continue;
            xx+=i*i;x+=i;y+=d[i];xy+=i*d[i];
            int p=origin+i*along;
            int outer=Math.max(g[p+d[i]/2*inward],g[p+d[i]/6*inward]);
            if(outer+19<g[p+(d[i]+size/55)*inward])shaded++;
        }
        if(shaded<best*.7)return null;
        slope=(xy*best-x*y)/(xx*best-x*x);intercept=(y-slope*x)/best;
        if(slope>-.3||intercept>size*.47||-intercept/slope>n*.47)return null;
        return new float[]{(float)slope,(float)intercept};
    }
    private static void merge(float[] band,int[] line,int size){
        if(line==null)return;
        for(int i=0;i<N;i++){
            int j=(2*i+1)*line.length/(2*N),v=line[j];
            if(v>0)for(int k=Math.max(0,j-4);k<Math.min(line.length,j+5);k++)v=Math.max(v,line[k]);
            if(v>0)band[i]=Math.max(band[i],(v+2f)/size);
        }
    }
    // A varnished tabletop can be as bright as paper. Require warm
    // colour all the way to the frame and a sustained neutral interior.
    private static int[] wood(int[] rgb,int origin,int along,int inward,int n,int size){
        int[] depth=new int[n];
        int count=0,limit=size/6;
        for(int i=0;i<n;i++){
            int p=origin+i*along,d=0;
            for(;d<limit;d++){
                int c=rgb[p+d*inward],r=c>>16&255,g=c>>8&255,b=c&255;
                if(r-b<46||g-b<16||r<112)break;
            }
            if(d<4||d>=limit)continue;
            int neutral=0;
            for(int k=d+2;k<d+14;k+=2){
                int c=rgb[p+k*inward],r=c>>16&255,g=c>>8&255,b=c&255;
                if(g>=122&&Math.abs(r-b)<45&&Math.abs(g-b)<35)neutral++;
            }
            if(neutral<5)continue;
            depth[i]=d;count++;
        }
        if(count<n/6)return null;
        int total=0;
        for(int i=0;i<n;){
            if(depth[i]==0){i++;continue;}
            int j=i+1;
            while(j<n&&depth[j]!=0&&Math.abs(depth[j]-depth[j-1])<=Math.max(3,size/90))j++;
            if(j-i<n/20)Arrays.fill(depth,i,j,0);
            else total+=j-i;
            i=j;
        }
        if(total<n/7)return null;
        // Close short breaks between two agreeing stretches of wood.
        for(int i=1;i<n-1;i++){
            if(depth[i]!=0||depth[i-1]==0)continue;
            int j=i+1;
            while(j<n&&depth[j]==0)j++;
            if(j<n&&j-i<=n/40&&Math.abs(depth[i-1]-depth[j])<=size/80)
                Arrays.fill(depth,i,j,Math.min(depth[i-1],depth[j]));
            i=j;
        }
        return depth;
    }

    static float[][] refine(int[] rgb,int[] gray,int w,int h,float[][] edges){
        int[] left=track(gray,0,w,1,h,w,w/8);
        int[] right=track(gray,w-1,w,-1,h,w,w/8);
        float[] br=diagonal(gray,w*h-1,-w,-1,h,w);
        float[] bl=diagonal(gray,(h-1)*w,-w,1,h,w);
        int[] warmRight=wood(rgb,w-1,w,-1,h,w),warmLeft=wood(rgb,0,w,1,h,w);
        int[] warmBottom=wood(rgb,(h-1)*w,1,-w,w,h);
        if(br==null&&bl==null&&(left==null||right==null)){
            if(warmRight==null&&warmLeft==null&&warmBottom==null)return edges;
            left=right=null;
        }
        float[][] mask=new float[4][N];
        for(int side=0;side<4;side++)
            for(int i=0;i<N;i++)mask[side][i]=edges[side][i*edges[side].length/N];
        merge(mask[0],warmLeft,w);merge(mask[2],warmRight,w);merge(mask[3],warmBottom,h);
        merge(mask[0],left,w);merge(mask[2],right,w);
        if(left!=null&&right!=null)merge(mask[1],track(gray,0,1,w,w,h,h/16),h);
        for(int j=0;j<2;j++){
            float[] line=j==0?bl:br;
            if(line==null)continue;
            for(int i=0;i<N;i++){
                float distance=line[1]+line[0]*((N-1-i)*h/(float)N);
                if(distance>0)mask[j*2][i]=Math.max(mask[j*2][i],(distance+1)/w);
            }
        }
        return mask;
    }
    // Complete a clipped ruling only on ruled stationery. A line must
    // reach the mask, follow the other lines and show a thin red ridge.
    // The output is an extrapolation of that line, never of the writing.
    static float[][] rulings(int[] p,int w,int h,float[][] mask){
        int end=mask[0].length-1;
        if(w<300||h<300||Math.max(mask[0][end],mask[2][end])<.10)return null;
        java.util.List<float[]> lines=new java.util.ArrayList<>();
        int gap=Math.max(3,w/155),step=Math.max(3,w/96),mid=w/2,last=-h;
        for(int row=h/4;row<h-gap;row++){
            if(row-last<h/55)continue;
            int start=-1;
            for(int i=-2;i<=2;i++)if(ridge(p,row*w+mid+i*step,gap*w)>0){start=mid+i*step;break;}
            if(start<0)continue;
            double sx=0,sy=0,xx=0,xy=0;
            int n=0,lo=w,hi=0;
            for(int dir=-1;dir<=1;dir+=2){
                double target=row;
                for(int x=start;x>=step&&x<w-step;x+=dir*step){
                    int center=(int)Math.round(target),best=-1,high=0;
                    for(int y=Math.max(gap,center-3);y<=Math.min(h-gap-1,center+3);y++){
                        int r=ridge(p,y*w+x,gap*w);
                        if(r>high){high=r;best=y;}
                    }
                    if(best<0)continue;
                    lo=Math.min(x,lo);hi=Math.max(x,hi);target=best;
                    n++;sx+=x;sy+=best;xx+=x*x;xy+=x*best;
                }
            }
            if(n*step<w*.43||hi-lo<w*.46||n*step<(hi-lo)*.69)continue;
            double a=(n*xy-sx*sy)/(n*xx-sx*sx),b=(sy-a*sx)/n;
            if(Math.abs(a)>.06||Math.abs(a*mid+b-row)>3)continue;
            int hits=0;
            for(int x=lo;x<=hi;x+=step){
                int y=(int)Math.round(a*x+b);
                if(y<=gap||y>=h-gap-1)continue;
                for(int j=-1;j<=1;j++)if(ridge(p,(y+j)*w+x,gap*w)>0){hits++;break;}
            }
            if(hits*step<(hi-lo)*.64)continue;
            lines.add(new float[]{(float)a,(float)b,lo,hi});last=row;
        }
        if(lines.size()<5)return null;
        java.util.List<float[]> extend=new java.util.ArrayList<>();
        for(int side=0;side<=2;side+=2){
            if(mask[side][end]<.10)continue;
            int limit=side==0?w:0,complete=0;
            for(float[] l:lines){
                int x=(int)l[side==0?2:3],y=Math.round(l[0]*x+l[1]);
                if(y<0||y>=h)continue;
                float depth=mask[side][y*(end+1)/h]*w;
                if(depth<w*.06){
                    limit=side==0?Math.min(limit,x):Math.max(limit,x);
                    complete++;continue;
                }
                if(complete<4||Math.abs((side==0?x:w-x)-depth)>w*.035)continue;
                if((side==0?x-limit:limit-x)<step)continue;
                extend.add(new float[]{x/(float)w,(l[0]*x+l[1]+.5f)/h,limit/(float)w,(l[0]*limit+l[1]+.5f)/h});
            }
        }
        return extend.isEmpty()?null:extend.toArray(new float[0][]);
    }
    private static int ridge(int[] p,int i,int gap){
        int red=p[i]>>16&255,g=p[i]>>8&255,b=p[i]&255;
        if(red<g+12||red<b+10)return 0;
        int depth=Math.min(p[i-gap]>>8&255,p[i+gap]>>8&255)-g;
        return depth>=12?depth:0;
    }
}
