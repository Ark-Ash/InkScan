package ink.scan;

import java.util.Arrays;

/** Luminance-only document finder and framing feedback. Coordinates follow the input sensor. */
public final class Vision {
    private static final int LIMIT=256, KEEP=7;
    private static final class Line {
        float m, b, score;
        Line(float m,float b,float score) { this.m=m; this.b=b; this.score=score; }
        float at(float t) { return m*t+b; }

        // A page edge should continue to its corners. Precompute support along
        // each candidate so checking a new pair of endpoints takes constant time.
        int[] hits, polarity;
        void measure(int[] a,int n,int size,int along,int across,int minEdge,int direction) {
            hits=new int[n+1]; polarity=new int[n+1];
            for(int t=0;t<n;t++) {
                int x=Math.round(at(t));
                int p=t*along+x*across;
                hits[t+1]=hits[t]; polarity[t+1]=polarity[t];
                if(x<1 || x>=size-1) continue;
                if(direction!=0){
                    // A bright key or glint has two close edges. Look beyond
                    // that thin band for a consistently brighter interior.
                    if(x>=4&&x<size-4){
                        int k=direction*across;
                        int inner=a[p+k*3]+a[p+k*4],outer=a[p-k*3]+a[p-k*4];
                        if(inner-outer>=2*minEdge){hits[t+1]++;polarity[t+1]++;}
                    }
                    continue;
                }
                int delta=a[p-across]-a[p+across];
                if(Math.abs(delta)<minEdge && x>=2 && x<size-2) delta=a[p-2*across]-a[p+2*across];
                if(Math.abs(delta)>=minEdge) {
                    hits[t+1]++;
                    polarity[t+1]+=delta>0 ? 1 : -1;
                }
            }
        }

        float support(float start,float end) {
            int i=Math.round(start*(hits.length-1)), j=Math.round(end*(hits.length-1));
            int k=Math.max(1,(j-i)/8);
            int middle=hits[j]-hits[i], tips=hits[i+k]-hits[i]+hits[j]-hits[j-k];
            if(Math.abs(polarity[j]-polarity[i])<(j-i)*.28f) return 0;
            return .6f*middle/(j-i)+.4f*tips/(k*2);
        }
    }

    public static float[] detect(byte[] y,int w,int h) {
        if (w<48 || h<48 || y==null || y.length/w<h) return null;
        boolean panel=litPanel(y,w,h);
        if(!panel){
            float[] paper=PaperEdges.detect(y,w,h);
            if(paper!=null)return paper;
        }
        float scale=Math.min(1f,LIMIT/(float)Math.max(w,h));
        int width=Math.round(w*scale), height=Math.round(h*scale);
        if (Math.min(width,height)<48) return null;
        int[] gray=new int[width*height];
        int d=(int)(.25f/scale);
        for(int r=0;r<height;r++) for(int c=0;c<width;c++) {
            int p=(int)((r+.5f)*h/height)*w+(int)((c+.5f)*w/width);
            gray[r*width+c]=((y[p-d*w-d]&255)+(y[p-d*w+d]&255)
                    +(y[p+d*w-d]&255)+(y[p+d*w+d]&255))/4;
        }
        if(panel){
            float[] lit=search(gray,width,height,9,true);
            if(lit!=null)return lit;
            float[] paper=PaperEdges.detect(y,w,h);
            if(paper!=null)return paper;
        }
        float[] detected=search(gray,width,height,14,false);
        if(detected==null) detected=search(gray,width,height,7,false);
        return detected;
    }

    // A small bright window on a dark screen can be far above or beside
    // the image center. Use directed edge votes in that scene only.
    private static boolean litPanel(byte[] y,int w,int h){
        int dark=0,bright=0;
        for(int j=0;j<32;j++)for(int i=0;i<32;i++){
            int v=y[((j*2+1)*h/64)*w+(i*2+1)*w/64]&255;
            if(v<110)dark++;
            if(v>198)bright++;
        }
        return dark>510&&bright>25&&bright<260;
    }

    private static float[] search(int[] gray,int width,int height,int minEdge,boolean panel){
        Line[][] sides=new Line[4][KEEP];
        findLines(gray,width,height,1,width,sides[0],sides[2],minEdge,panel);
        findLines(gray,height,width,width,1,sides[3],sides[1],minEdge,panel);
        float[] q=new float[8], best=null;
        float high=0;
        for(Line top:sides[0]) {
            if(top==null) break;
            for(Line bottom:sides[2]) {
                if(bottom==null) break;
                if(Math.abs(top.m-bottom.m)>.65f) continue;
                for(Line left:sides[3]) {
                    if(left==null) break;
                    if(!corner(q,0,top,left,width,height) || !corner(q,6,bottom,left,width,height)) continue;
                    for(Line right:sides[1]) {
                        if(right==null) break;
                        if(Math.abs(left.m-right.m)>.65f || !corner(q,2,top,right,width,height)
                                || !corner(q,4,bottom,right,width,height)) continue;
                        float area=((q[4]-q[0])*(q[7]-q[3])-(q[5]-q[1])*(q[6]-q[2]))*.5f;
                        if(area<.12f || q[2]-q[0]<.17f || q[4]-q[6]<.17f
                                || q[7]-q[1]<.17f || q[5]-q[3]<.17f) continue;
                        float alignment=Math.abs(top.m+left.m+bottom.m+right.m);
                        float a=top.support(q[0],q[2]), b=bottom.support(q[6],q[4]);
                        float c=left.support(q[1],q[7]), d2=right.support(q[3],q[5]);
                        float support=a+b+c+d2;
                        if(support<(panel?2.72f:minEdge<10?2.95f:2.68f)
                                || Math.min(Math.min(a,b),Math.min(c,d2))<(panel?.46f:.32f)) continue;
                        float score=(top.score+bottom.score+left.score+right.score)*support*support
                                *(.75f+.5f*Math.min(.6f,area))/(1+.55f*alignment);
                        if(score>high) {
                            high=score;
                            if(best==null) best=new float[8];
                            System.arraycopy(q,0,best,0,8);
                        }
                    }
                }
            }
        }
        return best;
    }

    // Search perpendicular to each predicted side on the higher-resolution still.
    // Ignore isolated text edges and spiral rings by fitting only consistent offsets.
    static float[] refine(byte[] y,int w,int h,float[] q){
        return fitSides(y,w,h,q,false);
    }

    // Only take a shortcut when all four edges are supported in the new frame.
    // Force a global search periodically and after gaps or any mismatch.
    private long searchedAt=-1;
    float[] detectPreview(byte[] y,int w,int h,long ms){
        if(y==null||w<48||h<48||y.length/w<h)return null;
        float[] anchor=outline();
        if(anchor!=null&&fresh()&&searchedAt>=0&&ms>=searchedAt&&ms-searchedAt<180){
            float[] local=fitSides(y,w,h,anchor,true);
            if(local!=null&&hasBorder(local,y,w,h)){
                float drift=0;
                for(int i=0;i<8;i++)drift=Math.max(drift,Math.abs(local[i]-anchor[i]));
                if(drift<.014f)return local;
            }
        }
        searchedAt=ms;
        float[] q=detect(y,w,h);
        return recover(y,w,h,q!=null&&hasBorder(q,y,w,h)?q:null);
    }

    // A textbook panel may have four straight, high-contrast sides. Check
    // for more lines of print beyond the box, well away from the edge.
    static boolean cutsText(byte[] y,int w,int h,float[] q){
        float span=Math.max(Math.max(q[2]-q[0],q[4]-q[6]),Math.max(q[7]-q[1],q[5]-q[3]));
        if(span<.72f)return false;
        int r=Math.max(2,Math.min(w,h)/220);
        for(int side=0;side<4;side++){
            int a=side*2,b=(a+2)%8;
            float x=q[a]*w,z=q[a+1]*h,dx=q[b]*w-x,dz=q[b+1]*h-z;
            float radius=(float)(Math.min(w,h)/Math.max(1,Math.hypot(dx,dz)));
            float u=dz*radius,v=-dx*radius;
            int rows=0,inkBands=0;
            for(int j=0;j<20;j++){
                float d=.045f+j*.008f;
                int light=0,marks=0,coverage=0;
                for(int i=0;i<64;i++){
                    float t=.08f+i*.0133f;
                    int col=(int)(x+t*dx+d*u),row=(int)(z+t*dz+d*v);
                    if(col<r||col>=w-r||row<r||row>=h-r)continue;
                    int p=row*w+col,c=y[p]&255;
                    int high=Math.max(Math.max(y[p+r]&255,y[p-r]&255),Math.max(y[p+r*w]&255,y[p-r*w]&255));
                    if(high>=101)light++;
                    if(high>=98&&high-c>23){marks++;coverage|=1<<(i/8);}
                }
                if(light>=33&&marks>=3&&Integer.bitCount(coverage)>=2){
                    rows++;inkBands|=coverage;
                }
            }
            if(rows>=5&&Integer.bitCount(inkBands)>=4)return true;
        }
        return false;
    }


    private static float[] recover(byte[] y,int w,int h,float[] q){
        if(y==null||w<160||h<160||y.length/w<h||Math.min(w,h)<.3*Math.max(w,h))return q;
        float a=q==null?0:((q[4]-q[0])*(q[7]-q[3])-(q[5]-q[1])*(q[6]-q[2]))*.5f;
        if(a>.84f&&a<.999f)return q;
        float[] near=PageRim.find(y,w,h);
        if(near!=null)return near;
        if(litPanel(y,w,h))return q;
        if(q!=null&&a<.72f&&cutsText(y,w,h,q))q=null;
        if(q==null)a=0;
        if(a>.44f&&a<.999f)return q;
        float[] page=new PageLocator(y,w,h).locate();
        if(page==null)return q;
        float area=((page[4]-page[0])*(page[7]-page[3])-(page[5]-page[1])*(page[6]-page[2]))*.5f;
        // Large partial views are handled by the full-page and close-up passes.
        if(area>.38f||cutsText(y,w,h,page))return q;
        for(float value:page)if(value<.045f||value>.955f)return q;
        return page;
    }

    // A line of handwriting may look like a page edge up close. Check for
    // persistent contrast across wider bands before accepting a new outline.
    static boolean hasBorder(float[] q,byte[] y,int w,int h){
        int strong=0,weak=0;
        double radius=Math.max(3,Math.min(w,h)*.016);
        for(int side=0;side<4;side++){
            int a=2*side,b=(a+2)%8;
            double x=q[a]*w,z=q[a+1]*h,dx=q[b]*w-x,dz=q[b+1]*h-z;
            double k=radius/Math.max(1,Math.hypot(dx,dz));
            int light=0,dark=0,mild=0,same=0,inside=0,outside=0;
            for(int i=0;i<32;i++){
                double t=.06+.88*(i+.5)/32;
                int left=(int)(x+t*dx-dz*k),right=(int)(x+t*dx+dz*k);
                int top=(int)(z+t*dz+dx*k),bottom=(int)(z+t*dz-dx*k);
                if(left<0||left>=w||right<0||right>=w||top<0||top>=h||bottom<0||bottom>=h)continue;
                int inner=y[top*w+left]&255,outer=y[bottom*w+right]&255;
                int diff=inner-outer;
                int l=(int)(x+t*dx-2*dz*k),r=(int)(x+t*dx+2*dz*k);
                int u=(int)(z+t*dz+2*dx*k),v=(int)(z+t*dz-2*dx*k);
                if(l>=0&&l<w&&r>=0&&r<w&&u>=0&&u<h&&v>=0&&v<h){
                    int a2=y[u*w+l]&255,b2=y[v*w+r]&255;
                    if(Math.abs(Math.max(inner,a2)-Math.max(outer,b2))<14)same++;
                    if(Math.abs(inner-a2)>=12)inside++;
                    if(Math.abs(outer-b2)>=12)outside++;
                }
                if(diff>=10)light++;
                if(diff<=-10)dark++;
                if(Math.abs(diff)>=5)mild+=Integer.signum(diff);
            }
            // Similar paper tone plus ink texture on BOTH sides suggests a
            // rule through the middle of the page, even on a patterned desk.
            if(same>=17&&inside>=7&&outside>=7)return false;
            if(Math.max(light,dark)>=16)strong++;
            if(Math.abs(mild)>=16)weak++;
        }
        return strong>=2||weak>=3;
    }

    static boolean clipped(float[] q){
        for(float c:q)if(c<=.003f||c>=.997f)return true;
        for(int i=0;i<4;i++){
            int a=2*i+1-i%2,b=(a+2)%8;
            if(Math.max(q[a],q[b])<.022f||Math.min(q[a],q[b])>.978f)return true;
        }
        return false;
    }

    private static float[] fitSides(byte[] y,int w,int h,float[] q,boolean live){
        float[] fallback=live?null:q;
        if(q==null||Math.min(w,h)<100)return fallback;
        double[][] lines=new double[4][3];
        int radius=Math.max(5,Math.min(w,h)/48), samples=live?24:64;
        for(int side=0;side<4;side++){
            int a=2*side,b=(a+2)%8;
            double x0=q[a]*w,y0=q[a+1]*h,dx=q[b]*w-x0,dy=q[b+1]*h-y0;
            double length=Math.hypot(dx,dy);
            if(length<30)return fallback;
            double nx=-dy/length,ny=dx/length;
            double ax=live?2.5*nx:nx,ay=live?2.5*ny:ny;
            int[] offsets=new int[samples],signs=new int[samples];
            for(int i=0;i<samples;i++){
                double u=(i+.5)/samples;
                int best=0;
                for(int d=-radius;d<=radius;d++){
                    double x=x0+u*dx+d*nx,z=y0+u*dy+d*ny;
                    int l=(int)(x-ax),r=(int)(x+ax),top=(int)(z-ay),bottom=(int)(z+ay);
                    if(l<0||r<0||top<0||bottom<0||l>=w||r>=w||top>=h||bottom>=h)continue;
                    int diff=(y[bottom*w+r]&255)-(y[top*w+l]&255);
                    int weight=Math.min(110,Math.abs(diff))*radius/(radius+Math.abs(d));
                    if(weight>best&&Math.abs(diff)>=9){best=weight;offsets[i]=d;signs[i]=Integer.signum(diff);}
                }
            }
            int best=0;
            double slope=0,base=0;
            for(int i=0;i<samples/2;i++)if(signs[i]!=0){
                for(int j=i+samples/3;j<samples;j++)if(signs[i]==signs[j]){
                    double m=(offsets[j]-offsets[i])/(double)(j-i),b0=offsets[i]-i*m;
                    int n=0;
                    double sx=0,sy=0,sxx=0,sxy=0;
                    for(int k=0;k<samples;k++)if(signs[k]==signs[i]&&Math.abs(offsets[k]-b0-k*m)<(live?2.9:1.65)){
                        n++;sx+=k;sy+=offsets[k];sxx+=k*k;sxy+=k*offsets[k];
                    }
                    if(n>best&&n>=samples*.52){
                        best=n;double fit=(sxy*n-sx*sy)/(sxx*n-sx*sx);
                        slope=fit*samples;base=(sy-fit*sx)/n-.5*fit;
                    }
                }
            }
            if(live&&best<13)return null;
            if(Math.abs(base)>radius+1||Math.abs(base+slope)>radius+1){if(live)return null;base=0;slope=0;}
            double A=-(dy+ny*slope),B=dx+nx*slope;
            lines[side]=new double[]{A,B,A*(x0+nx*base)+B*(y0+ny*base)};
        }
        float[] result=new float[8];
        for(int i=0;i<4;i++){
            double[] l=lines[(i+3)%4],r=lines[i];
            double det=l[0]*r[1]-l[1]*r[0];
            if(Math.abs(det)<1)return fallback;
            float x=(float)((l[2]*r[1]-l[1]*r[2])/det/w),z=(float)((l[0]*r[2]-l[2]*r[0])/det/h);
            if(!(x>=0&&x<=1&&z>=0&&z<=1)||Math.abs(x-q[i*2])>.032f||Math.abs(z-q[i*2+1])>.032f)return fallback;
            result[i*2]=x;result[i*2+1]=z;
        }
        return result;
    }

    static float[] detectStill(byte[] y,int w,int h,float[] preview){
        float[] photo=detect(y,w,h);
        if(photo!=null&&!hasBorder(photo,y,w,h))photo=null;
        if(photo!=null&&preview!=null&&litPanel(y,w,h)){
            // Two shared corners and a reversed outer edge indicate that a
            // desk edge was joined to the display during preview.
            int same=0;
            for(int i=0;i<8;i+=2)
                if(Math.hypot(preview[i]-photo[i],preview[i+1]-photo[i+1])<.05)same++;
            if(same>=2&&brightOutline(photo,y,w,h)&&!brightOutline(preview,y,w,h))preview=null;
        }
        float[] q=PageBoundary.check(y,w,h,refine(y,w,h,chooseStill(preview,photo)));
        return recover(y,w,h,PageBoundary.protect(y,w,h,q));
    }

    private static boolean brightOutline(float[] q,byte[] y,int w,int h){
        for(int i=0;i<8;i+=2){
            int j=(i+2)%8,n=0;
            float dx=(q[j]-q[i])*w,dy=(q[j+1]-q[i+1])*h;
            double k=Math.max(3,.013*Math.min(w,h))/Math.max(1,Math.hypot(dx,dy));
            for(int m=1;m<16;m++){
                double x=q[i]*w+dx*m/16,z=q[i+1]*h+dy*m/16;
                int a=(int)(x-dy*k),b=(int)(x+dy*k),c=(int)(z+dx*k),d=(int)(z-dx*k);
                if(a>=0&&a<w&&b>=0&&b<w&&c>=0&&c<h&&d>=0&&d<h
                        &&(y[c*w+a]&255)>(y[d*w+b]&255)+8)n++;
            }
            if(n<8)return false;
        }
        return true;
    }

    static float[] chooseStill(float[] preview,float[] photo){
        if(preview==null)return photo;
        if(photo==null)return preview;
        // A second sheet on the desk must not steal a previously tracked target.
        for(int i=0;i<8;i++)if(Math.abs(preview[i]-photo[i])>.065f)return preview;
        return photo;
    }

    private static boolean corner(float[] q,int i,Line row,Line col,int w,int h) {
        if(Math.abs(row.m+col.m)>.93f) return false;
        float x=(col.b+col.m*row.b)/(1-col.m*row.m), y=row.at(x);
        if(x<-.03f*w || x>1.03f*w || y<-.03f*h || y>1.03f*h) return false;
        q[i]=Math.min(1,Math.max(0,(x+.5f)/w));
        q[i+1]=Math.min(1,Math.max(0,(y+.5f)/h));
        return true;
    }

    // Sweep both axes by swapping strides. Each local peak votes for a family of lines.
    // Cap the vote so long faint boundaries can beat short strokes of dark ink.
    private static void findLines(int[] a,int n,int size,int along,int across,Line[] low,Line[] high,int minEdge,boolean panel) {
        // Peaks cannot be adjacent. Store each position and capped vote in one char.
        char[] peaks=new char[n*size/4];
        int[] end=new int[n];
        int count=0;
        for(int t=1;t<n-1;t+=2) {
            int last=0, prev=0;
            for(int x=1;x<size-1;x++) {
                int p=t*along+x*across;
                int grad=Math.abs(a[p+across]-a[p-across]);
                if(prev>=minEdge-1 && prev>last && prev>=grad) {
                    int sign=panel&&a[p]<a[p-2*across]?128:0;
                    peaks[count++]=(char)(((x-1)<<8)|sign|Math.min(panel?32:minEdge<10?10:42,prev));
                }
                last=prev;
                prev=grad;
            }
            end[t]=count;
        }
        int[] votes=new int[size*2+2*n+8];
        int offset=size+n+3;
        int[] opposite=panel?new int[votes.length]:votes;
        int maxSlope=panel?n/5:n/2;
        for(int slope=-maxSlope;slope<=maxSlope;slope++) {
            float m=2f*slope/n;
            Arrays.fill(votes,0);
            if(panel)Arrays.fill(opposite,0);
            int k=0;
            for(int t=1;t<n-1;t+=2) {
                int shift=offset+Math.round(m*(n*.5f-t));
                while(k<end[t]) {
                    int peak=peaks[k++];
                    int[] bin=(peak&128)==0?votes:opposite;
                    bin[(peak>>8)+shift]+=peak&127;
                }
            }
            for(int pass=0;pass<(panel?2:1);pass++){
                int[] bins=pass==0?votes:opposite;
                for(int x=1;x<size-1;x++) {
                    if(!panel&&Math.abs(x-size*.5f)<size*.09f) continue;
                    int i=x+offset;
                    int v=bins[i-1]+bins[i]*2+bins[i+1];
                    if(v<(minEdge<10?3:6)*n || v<bins[i-2]+bins[i-1]*2+bins[i]
                            || v<=bins[i]+bins[i+1]*2+bins[i+2]) continue;
                    float b=x-m*n*.5f+(bins[i+1]-bins[i-1])/(float)(v-bins[i]);
                    Line[] set=panel?(pass==0?low:high):(x<size*.5f?low:high);
                    float score=v/(float)n;
                    if(set[KEEP-1]!=null && set[KEEP-1].score>=score) continue;
                    int j=0;
                    while(j<KEEP && set[j]!=null) {
                        Line l=set[j];
                        if(Math.abs(l.at(n*.5f)-x)<size*.035f && Math.abs(m-l.m)<.12f) break;
                        j++;
                    }
                    if(j<KEEP && set[j]!=null && set[j].score>=score) continue;
                    j=Math.min(j,KEEP-1);
                    while(j>0 && set[j-1].score<score) {
                        set[j]=set[j-1];
                        j--;
                    }
                    set[j]=new Line(m,b,score);
                }
            }
        }
        for(Line l:low) if(l!=null) l.measure(a,n,size,along,across,minEdge,panel?1:0);
        for(Line l:high) if(l!=null) l.measure(a,n,size,along,across,minEdge,panel?-1:0);
    }

    public static boolean sharp(byte[] y,int w,int h) {
        if(y==null || w<16 || h<16 || y.length/w<h) return false;
        int step=Math.max(1,Math.min(w,h)/260);
        int edges=0, crisp=0;
        for(int r=6;r<h-6;r+=step) for(int c=6;c<w-6;c+=step) {
            int p=r*w+c;
            int dx=Math.abs((y[p+1]&255)-(y[p-1]&255));
            int dy=Math.abs((y[p+w]&255)-(y[p-w]&255));
            int dir=dx>dy?1:w;
            int near=Math.max(dx,dy);
            if(near<22) continue;
            edges++;
            int far=Math.abs((y[p+dir*4]&255)-(y[p-dir*4]&255));
            if(near>=35 && near*2>=far) crisp++;
        }
        return crisp>Math.max(15,edges/6);
    }
    private final PageTrack track=new PageTrack();
    private boolean fresh;
    private State state=State.SEARCH;
    enum State { TRACKING, SEARCH, EDGE, DARK, FOCUS, STEADY }
    synchronized State state(){return state;}
    synchronized float[] outline(){return track.box==null?null:track.box.clone();}
    synchronized boolean fresh(){return fresh;}
    synchronized void restart(){track.clear();interrupt();searchedAt=-1;}
    synchronized void interrupt(){fresh=false;state=State.SEARCH;}

    // Only report what is visible. The shutter belongs exclusively to Capture.snap().
    synchronized void analyze(float[] detected,byte[] data,int w,int h,long ms){
        fresh=track.observe(detected,ms);
        if(detected!=null&&clipped(detected)){state=State.EDGE;return;}
        if(!fresh){state=track.box==null?State.SEARCH:State.TRACKING;return;}
        float distance=0;
        for(int i=0;i<8;i++)distance+=Math.abs(detected[i]-track.box[i]);
        state=distance>.135f?State.TRACKING:inspect(track.box,data,w,h);
    }

    // Never let a sharp table edge compensate for an out-of-focus sheet.
    private static State inspect(float[] q,byte[] data,int w,int h){
        if(q==null||q.length!=8||data==null||w<48||h<48||data.length/w<h)return State.SEARCH;
        for(float x:q)if(!(x>.003f&&x<.997f))return State.EDGE;
        int n=0,bright=0,edges=0,crisp=0;

        for(int row=0;row<180;row++){
            float v=.06f+(row+.5f)*.88f/180;
            float lx=q[0]+v*(q[6]-q[0]),rx=q[2]+v*(q[4]-q[2]);
            float ly=q[1]+v*(q[7]-q[1]),ry=q[3]+v*(q[5]-q[3]);
            for(int col=0;col<180;col++){
                float u=.06f+(col+.5f)*.88f/180;
                int x=(int)((lx+u*(rx-lx))*w), y=(int)((ly+u*(ry-ly))*h);
                if(x<5||y<5||x>=w-5||y>=h-5)continue;
                int i=x+y*w;n++;bright+=data[i]&255;
                int dx=Math.abs((data[i+1]&255)-(data[i-1]&255));
                int dy=Math.abs((data[i+w]&255)-(data[i-w]&255));
                int near=Math.max(dx,dy), dir=dx>dy?1:w;
                if(near<17)continue;
                edges++;
                int far=Math.abs((data[i+4*dir]&255)-(data[i-4*dir]&255));
                if(near>=24&&near*5>=3*far)crisp++;
            }
        }
        if(n==0||bright<55*n)return State.DARK;
        return crisp<Math.max(14,edges/8)?State.FOCUS:State.STEADY;
    }
}
