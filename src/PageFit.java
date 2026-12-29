package ink.scan;

import java.util.Arrays;

/** Measured on a small, rectified copy. All lengths are normalized so that
 * the exact same fit can drive the preview, crop editor and full size save. */
final class PageFit {
    static final PageFit NONE=new PageFit(0,0,null);
    final double top,bottom; // rule directions in degrees at the top and bottom
    private final float[][] edges,finished; // left, top, right, bottom
    private final float[] margins;
    final float[][] lines;
    private PageFit(double t,double b,float[][] e){this(t,b,e,new float[4],e,null);}
    private PageFit(double t,double b,float[][] e,float[] m,float[][] f,float[][] rules){lines=rules;finished=f;top=t;bottom=b;edges=e;margins=m;}

    static PageFit analyze(int[] p,int w,int h){
        if(w<160||h<160)return NONE;
        int[] gray=new int[w*h];
        int light=0;
        for(int i=0;i<gray.length;i++){
            int c=p[i],r=c>>16&255,g=c>>8&255,b=c&255;
            int y=(77*r+150*g+29*b)>>8;
            gray[i]=y;
            if(y>124&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<58)light++;
        }
        if(light<gray.length/3||Pixels.display(p,w,h))return NONE;
        float[][] edges={edge(gray,0,w,1,h,w),edge(gray,0,1,w,w,h),
            edge(gray,w-1,w,-1,h,w),edge(gray,(h-1)*w,1,-w,w,h)};
        double[] angles=ruled(p,gray,w,h);
        float[] m={safeMargin(edges[0],gray,0,w,1,h,w),safeMargin(edges[1],gray,0,1,w,w,h),
            safeMargin(edges[2],gray,w-1,w,-1,h,w),safeMargin(edges[3],gray,(h-1)*w,1,-w,w,h)};
        float[][] mask=Pixels.illustrated(p,w,h)?edges:PageFinish.refine(p,gray,w,h,edges);
        return new PageFit(angles[0],angles[1],edges,m,mask,mask==edges?null:PageFinish.rulings(p,w,h,mask));
    }

    // The desk may touch only one corner. In that case the contour is
    // still useful, but a rectangular trim would also cut the opposite end.
    private static float safeMargin(float[] band,int[] gray,int start,int along,int inward,int n,int size){
        float[] sorted=band.clone();Arrays.sort(sorted);
        float margin=sorted[sorted.length-3];
        if(margin==0)return 0;
        int depth=Math.round(margin*size),marks=0;
        for(int i=n/25;i<n-n/25;i++){
            int j=i*band.length/n;
            if(band[j]>0||band[j-1]>0||band[j+1]>0)continue;
            int p=start+i*along;
            for(int d=0;d<=depth+1;d++,p+=inward){
                int light=Math.max(gray[p+2*inward],Math.max(gray[p-2*along],gray[p+2*along]));
                if(light-gray[p]>=23&&light>=85){
                    if(++marks>=2)return 0;
                    break;
                }
            }
        }
        return margin;
    }

    // Follow an outside strip only if it touches the border, runs for
    // several samples and ends at a much brighter paper plateau.
    private static float[] edge(int[] y,int origin,int along,int inward,int n,int size){
        int depth=Math.max(5,size/25),bins=128;
        float[] rim=new float[bins],raw=new float[bins];
        for(int k=0;k<bins;k++){
            int from=Math.max(0,(k*n)/bins),to=(k+1)*n/bins;
            int hits=0,best=0,touching=0;
            for(int t=from;t<to;t++){
                int i=origin+along*t;
                int paper=0;
                for(int j=depth;j<depth+7;j++)paper=Math.max(paper,y[i+j*inward]);
                int cutoff=paper-Math.max(24,paper/8);
                if(paper<128)continue;
                int first=0;
                while(first<depth/2&&y[i+first*inward]>=cutoff)first++;
                if(first>=depth/2)continue;
                for(int d=first+1;d<=depth;d++){
                    int u=i+inward*d;
                    if(y[u]>=cutoff&&y[u+inward]>=cutoff&&y[u+2*inward]>=cutoff){
                        // A smooth lighting ramp is not the edge of the sheet.
                        int before=i+Math.max(first,d-2)*inward;
                        if(y[i+first*inward]+27<=paper&&y[u+inward]-y[before]>=18&&(first==0||d-first>=3)){
                            if(first==0)touching++;
                            hits++;best=Math.max(best,d);
                        }
                        break;
                    }
                }
            }
            // Negative marks provisional runs behind a reflection.
            if(hits*3>=2*(to-from))raw[k]=(touching*2>=to-from?1:-1)*(best+1f)/size;
        }
        for(int i=0;i<bins;i++)if(raw[i]<0){
            int j=i;
            while(j<bins&&raw[j]<0)j++;
            boolean connected=j-i<=16&&(i>0&&raw[i-1]>0||j<bins&&raw[j]>0);
            for(int k=i;k<j;k++)raw[k]=connected?-raw[k]:0;
            i=j-1;
        }
        for(int i=0;i<bins;i++){
            int supported=0;
            for(int j=Math.max(0,i-3);j<=Math.min(bins-1,i+3);j++)if(raw[j]>0)supported++;
            if(supported>=3){
                rim[i]=raw[i];
                if(i>0&&i+1<bins&&raw[i]==0)rim[i]=Math.min(raw[i-1],raw[i+1]);
            }
        }
        // A printed character can touch a border. Require a continuous
        // strip before clipping, even with a strong local response.
        for(int i=0;i<bins;){
            if(rim[i]==0){i++;continue;}
            int j=i+1;
            while(j<bins&&rim[j]>0)j++;
            if(j-i<14)Arrays.fill(rim,i,j,0);
            i=j;
        }
        // Two adjacent desk strips can obscure the paper plateau at a
        // corner. Continue only a supported boundary through that gap.
        for(int end:new int[]{0,bins-1}){
            int step=end==0?1:-1;
            for(int k=1;k<=5;k++){
                int j=end+step*k;
                if(rim[j]>0&&rim[j+step]>0){
                    for(int z=0;z<k;z++)rim[end+z*step]=Math.max(rim[end+z*step],rim[j]);
                    break;
                }
            }
        }
        return rim;
    }

    // Vote for long, thin ridges rather than text baselines. Separate bands
    // let us measure horizontal convergence as well as a single roll angle.
    private static double[] ruled(int[] rgb,int[] gray,int w,int h){
        int stride=Math.max(2,w/320),gap=Math.min(h/16,Math.max(3,w/220)),pad=w/8+4;
        int cols=(w-1)/stride+1;
        int[] points=new int[cols*h],weights=new int[cols*h],ends=new int[cols];
        int used=0;
        for(int k=0;k<cols;k++){
            int x=k*stride;
            if(x>w/14&&x<w-w/14)for(int y=h/16;y<h-h/16;y++){
                int i=y*w+x,v=gray[i];
                if(v>gray[i-w]||v>=gray[i+w])continue;
                int ridge=Math.min(gray[i-w*gap],gray[i+w*gap])-v;
                if(ridge<8)continue;
                int c=rgb[i],red=(c>>16&255)-Math.max(c>>8&255,c&255);
                points[used]=y;
                weights[used++]=red>6?3:1;
            }
            ends[k]=used;
        }
        double[] zero={0,0};
        if(used<cols)return zero;
        int bins=12,len=h+2*pad;
        int[] votes=new int[len],mask=new int[len],best=new int[bins],row=new int[bins];
        double[] slopes=new double[bins];
        for(int step=-48;step<=48;step++){
            double slope=Math.tan(Math.toRadians(step*.125));
            Arrays.fill(votes,0);Arrays.fill(mask,0);
            int pos=0;
            for(int k=0;k<cols;k++){
                int shift=pad-(int)Math.round(slope*(k*stride-w*.5));
                int bit=1<<(k*12/cols);
                while(pos<ends[k]){
                    int y=points[pos]+shift;
                    votes[y]+=weights[pos++];mask[y]|=bit;
                }
            }
            for(int y=h/14;y<h-h/14;y++){
                int j=pad+y,b=y*bins/h;
                int score=votes[j-1]+2*votes[j]+votes[j+1];
                if(score<=best[b]||score<cols*.51||Integer.bitCount(mask[j-1]|mask[j]|mask[j+1])<8)continue;
                best[b]=score;slopes[b]=slope;row[b]=y;
            }
        }
        int count=0;
        double[] x=new double[bins],a=new double[bins];
        for(int b=0;b<bins;b++)if(best[b]>0){
            double sx=0,sy=0,sxx=0,sxy=0,n=0;
            int matched=0,start=0;
            for(int k=0;k<cols;k++){
                double dx=k*stride-w*.5,target=row[b]+slopes[b]*dx;
                int j=-1;
                for(int i=start;i<ends[k];i++){
                    if(Math.abs(points[i]-target)>2)continue;
                    if(j<0||weights[i]>weights[j]||weights[i]==weights[j]&&Math.abs(points[i]-target)<Math.abs(points[j]-target))j=i;
                }
                start=ends[k];
                if(j<0)continue;
                int wt=weights[j];n+=wt;matched++;
                sx+=wt*dx;sy+=wt*points[j];sxx+=wt*dx*dx;sxy+=wt*dx*points[j];
            }
            if(matched<cols*.34||count>0&&row[b]-x[count-1]*h<h*.018)continue;
            x[count]=row[b]/(double)h;
            a[count++]=Math.toDegrees(Math.atan((n*sxy-sx*sy)/(n*sxx-sx*sx)));
        }
        if(count<3||x[count-1]-x[0]<.21)return zero;
        // Robust slope from separated pairs. A lone heading, underline or
        // diagram is not enough evidence to rotate an entire scan.
        double[] pairs=new double[bins*bins];
        int n=0;
        for(int i=0;i<count;i++)for(int j=i+1;j<count;j++)
            if(x[j]-x[i]>.20)pairs[n++]=(a[j]-a[i])/(x[j]-x[i]);
        if(n==0)return zero;
        Arrays.sort(pairs,0,n);
        double drift=pairs[n/2];
        if(Math.abs(drift)<.34||Math.abs(drift)>4||count<5||x[count-1]-x[0]<.5)drift=0;
        for(int i=0;i<count;i++)pairs[i]=a[i]-drift*x[i];
        Arrays.sort(pairs,0,count);
        double start=pairs[count/2];
        int agree=0;
        for(int i=0;i<count;i++)if(Math.abs(pairs[i]-start)<.37)agree++;
        if(agree<3||agree*3<count*2||Math.max(Math.abs(start),Math.abs(start+drift))>6)return zero;
        if(drift==0&&Math.abs(start)<.12)return zero;
        return new double[]{start,start+drift};
    }

    boolean hasCompletion(){return finished!=edges;}

    Map map(int w,int h,int angle,boolean smart,float[] trim){
        return new Map(w,h,angle,smart,trim);
    }

    final class Map {
        final int width,height;
        final float[] dst,outline;
        private final double w,h,sin,cos,drift,tilt;
        private double left,up;
        private Map(int widthIn,int heightIn,int angle,boolean smart,float[] trim){
            w=widthIn;h=heightIn;
            // Both vertical sides are already rectified by the camera
            // homography. Level the rulings without leaning those sides,
            // then apply the user's true rotation around the page center.
            tilt=.5*(Math.tan(Math.toRadians(top))+Math.tan(Math.toRadians(bottom)));
            double turn=Math.toRadians(angle*.1);
            sin=Math.sin(turn);cos=Math.cos(turn);
            drift=Math.max(-.15,Math.min(.15,(Math.tan(Math.toRadians(bottom))-Math.tan(Math.toRadians(top)))*w/h));
            float[] margin=smart?margins:new float[4];
            float[] box=quad(margin[0],margin[1],1-margin[2],1-margin[3]);
            // Keep the paper corners when requested. In smart mode cap
            // the extra trim caused by roll: an inscribed rectangle can
            // otherwise cut through a page number close to the corner.
            // Automatic leveling must not trim the high and low ends of
            // the first or last line on pages with no spare margin.
            boolean inner=smart&&angle!=0&&Math.min(w,h)>Math.max(w,h)*.3;
            double x0=inner?Math.max(box[0],box[6]):Math.min(box[0],box[6]);
            double y0=inner?Math.max(box[1],box[3]):Math.min(box[1],box[3]);
            double x1=inner?Math.min(box[2],box[4]):Math.max(box[2],box[4]);
            double y1=inner?Math.min(box[5],box[7]):Math.max(box[5],box[7]);
            if(inner){
                x0=Math.min(x0,(-.5+margin[0]+.003)*w);
                x1=Math.max(x1,(.5-margin[2]-.003)*w);
                y0=Math.min(y0,(-.5+margin[1]+.003)*h);
                y1=Math.max(y1,(.5-margin[3]-.003)*h);
            }
            left=x0+trim[0]*(x1-x0);up=y0+trim[1]*(y1-y0);
            width=Math.max(1,(int)Math.round((x1-x0)*(trim[2]-trim[0])));
            height=Math.max(1,(int)Math.round((y1-y0)*(trim[5]-trim[1])));
            dst=quad(0,0,1,1);
            outline=edges==null?dst:contour(smart?finished:edges);
        }
        float[] point(double u,double v){
            double x=(u-.5)*w,y=(v-.5)*h-tilt*x,den=1+drift*(u-.5);
            return new float[]{(float)((cos*x-sin*y)/den-left),(float)((sin*x+cos*y)/den-up)};
        }
        private float[] quad(float l,float t,float r,float b){
            float[] q={l,t,r,t,r,b,l,b};
            for(int i=0;i<8;i+=2){
                float[] xy=point(q[i],q[i+1]);q[i]=xy[0];q[i+1]=xy[1];
            }
            return q;
        }
        private float[] contour(float[][] edges){
            int n=edges[0].length;
            float[] points=new float[8*(n+1)];
            for(int side=0;side<4;side++)for(int i=0;i<=n;i++){
                int j=side<2?i:n-i;
                float u=j/(float)n;
                float[] band=edges[(side+1)%4];
                float d=Math.max(band[Math.max(0,j-1)],band[Math.min(n-1,j)]);
                // Clip the ends to the adjacent boundary so the four
                // polylines cannot form a second, filled loop at a corner.
                int end=side==0||side==3?0:n-1;
                int axis=side%2;
                u=Math.max(edges[axis][end],Math.min(1-edges[axis+2][end],u));
                float[] xy=side==0?point(u,d):side==1?point(1-d,u):side==2?point(u,1-d):point(d,u);
                int k=2*(side*(n+1)+i);points[k]=xy[0];points[k+1]=xy[1];
            }
            return points;
        }

        // Inverse of the same transform, for the editable source quadrilateral.
        float[] sourceBox(){
            float[] q=ScanPlan.full();
            for(int i=0;i<8;i+=2){
                double a=q[i]*width+left,b=q[i+1]*height+up;
                double u=(cos*a+sin*b)/w,v=(cos*b-sin*a+tilt*u*w)/h;
                double k=1-drift*u;
                q[i]=(float)Math.max(0,Math.min(1,.5+u/k));
                q[i+1]=(float)Math.max(0,Math.min(1,.5+v/k));
            }
            return q;
        }
    }
}
