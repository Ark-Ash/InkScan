package ink.scan;

import java.util.Arrays;

/** Luminance-only document finder and automatic shutter. Coordinates follow the input sensor. */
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
        return q!=null&&hasBorder(q,y,w,h)?q:null;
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
        return refine(y,w,h,chooseStill(preview,photo));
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
    private boolean paused;
    private int recovered;
    private boolean fresh;
    synchronized float[] outline(){return track.box==null?null:track.box.clone();}
    synchronized boolean fresh(){return fresh;}
    synchronized void restart(){track.clear();interrupt();paused=false;fresh=false;recovered=0;}

    synchronized boolean analyze(float[] detected,byte[] data,int w,int h,long ms,int hold){
        if(track.box==null&&detected!=null&&clipped(detected)){
            restart();state=State.EDGE;return false;
        }
        fresh=track.observe(detected,ms);
        if(!fresh){
            recovered=0;progress=0;
            if(track.box!=null){
                paused=true;
                state=State.TRACKING;
                return false;
            }
            paused=false;
            return update(null,data,w,h,ms,hold);
        }
        if(paused){
            if(anchor!=null)since+=Math.max(0,ms-lastMs);
            paused=false;
        }
        // Never smooth an off-screen corner or a moving document into eligibility.
        if(clipped(detected)){
            interrupt();state=State.EDGE;recovered=0;return false;
        }
        float distance=0;
        for(int i=0;i<8;i++)distance+=Math.abs(detected[i]-track.box[i]);
        if(distance>.135f){interrupt();state=State.TRACKING;recovered=0;return false;}
        recovered++;
        boolean fire=update(track.box,data,w,h,ms,hold);
        return fire&&recovered>=2;
    }

    enum State { TRACKING, SEARCH, EDGE, DARK, FOCUS, STEADY, SAVED, READY }
    private long since,lastMs=-1;
    private int samples;
    private float[] anchor;
    private int[] initial,latest,captured;
    private boolean turned;
    private State state=State.SEARCH;
    private float progress;
    State state(){return state;}
    float progress(){return progress;}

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

    synchronized void interrupt(){anchor=null;progress=0;samples=0;lastMs=-1;latest=null;}
    synchronized int[] snapshot(){return latest;}
    synchronized void saved(int[] page){captured=page;turned=false;interrupt();}
    synchronized int[] reserve(int[] page){
        int[] previous=captured;
        saved(page);
        return previous;
    }
    public synchronized void saved(){saved(latest);}
    public synchronized void reset(){restart();saved(null);latest=null;state=State.SEARCH;}

    public boolean update(float[] quad,byte[] y,int w,int h,long elapsedMs) {
        return update(quad,y,w,h,elapsedMs,600);
    }
    synchronized boolean update(float[] quad,byte[] y,int w,int h,long ms,int hold) {
        state=inspect(quad,y,w,h);
        if(state!=State.STEADY) {
            latest=null;
            if(captured!=null && (quad==null||state==State.FOCUS))turned=true;
            interrupt();
            return false;
        }
        int[] print=fingerprint(quad,y,w,h);
        latest=print;
        // Held duplicates must not accumulate time toward the next shutter.
        if(captured!=null&&!newPage(captured,print)){
            anchor=null;samples=0;progress=0;state=State.SAVED;return false;
        }
        boolean stable=anchor!=null && ms>lastMs && ms-lastMs<=320;
        lastMs=ms;
        float drift=0;
        for(int i=0;i<8&&stable;i++){
            float delta=Math.abs(anchor[i]-quad[i]);
            if(delta>.034f)stable=false;
            drift+=delta;
        }
        if(drift>.115f)stable=false;
        if(!stable || changed(initial,print) || differentText(initial,print)){
            anchor=quad.clone();since=ms;initial=print;samples=0;
        }
        samples++;
        progress=Math.min(1f,Math.min(samples/4f,(ms-since)/(float)hold));
        if(progress<1)return false;
        state=State.READY;return true;
    }

    // Estimate local paper luminance so moving shadows do not count as new writing.
    private static int[] fingerprint(float[] q,byte[] y,int w,int h) {
        int[] out=new int[1024+96*96],white=new int[8*8];
        for(int row=0;row<192;row++){
            float v=.045f+(row+.5f)*.91f/192;
            float x0=q[0]+v*(q[6]-q[0]), x1=q[2]+v*(q[4]-q[2]);
            float y0=q[1]+v*(q[7]-q[1]), y1=q[3]+v*(q[5]-q[3]);
            for(int col=0;col<192;col++){
                float u=.045f+(col+.5f)*.91f/192;
                int px=(int)((x0+u*(x1-x0))*w), py=(int)((y0+u*(y1-y0))*h);
                int pos=px+py*w;
                int v0=y[pos]&255;
                if(px>1&&px<w-2&&py>1&&py<h-2){
                    int dx=Math.abs((y[pos-2]&255)-(y[pos+2]&255));
                    int dy=Math.abs((y[pos-2*w]&255)-(y[pos+2*w]&255));
                    out[1024+(row/2)*96+col/2]+=Math.min(96,Math.max(dx,dy));
                }
                out[(row/6)*32+col/6]+=v0;
                int j=(row/24)*8+col/24;
                white[j]=Math.max(white[j],v0);
            }
        }
        for(int i=0;i<1024;i++){
            int light=Math.max(65,white[(i/128)*8+(i%32)/4]);
            out[i]=Math.max(0,255-out[i]*255/(36*light));
        }
        // Remove repeated horizontal and vertical rules from the texture.
        for(int row=0;row<96;row+=16)for(int col=0;col<96;col+=16){
            int base=1024+row*96+col;
            for(int j=0;j<16;j++){
                int sum=0;
                for(int i=0;i<16;i++)sum+=out[base+j*96+i];
                for(int i=0;i<16;i++)out[base+j*96+i]-=sum/16;
            }
            for(int i=0;i<16;i++){
                int sum=0;
                for(int j=0;j<16;j++)sum+=out[base+j*96+i];
                for(int j=0;j<16;j++)out[base+j*96+i]-=sum/16;
            }
        }
        return out;
    }

    private boolean newPage(int[] a,int[] b){
        // Large local occlusions can move the mean enough to pass changed().
        // Require differences across the page or a change in stroke texture.
        int affected=0,large=0;
        for(int i=0;i<1024;i++){
            int d=Math.abs(a[i]-b[i]);
            if(d>12)affected++;
            if(d>28)large++;
        }
        if(affected>=175&&changed(a,b))return true;
        if(turned&&large*20<1024&&localChange(a,b))return true;
        return differentText(a,b);
    }

    private static boolean localChange(int[] a,int[] b){
        // Ignore binding, page shadows and background that enter along the outer margin.
        for(int y=3;y<29;y++)for(int x=3;x<29;x++){
            int sum=0;
            for(int j=-1;j<=1;j++)for(int i=-1;i<=1;i++){
                int p=(y+j)*32+x+i;sum+=a[p]-b[p];
            }
            if(Math.abs(sum)>9*65)return true;
        }
        return false;
    }

    // Match local stroke texture after compensating for small corner errors.
    // A fingertip or gutter can disturb a few tiles without replacing the page.
    private static final int[] SHIFTS={0,-1,1,-2,2,-3,3,-4,4};
    private static boolean differentText(int[] a,int[] b){
        int same=0,used=0;
        for(int y=12;y<84;y+=18)for(int x=12;x<84;x+=18){
            int origin=1024+y*96+x;
            int sa=0,aa=0;
            for(int j=0;j<18;j+=2)for(int i=0;i<18;i+=2){
                int u=a[origin+j*96+i];sa+=u;aa+=u*u;
            }
            int va=81*aa-sa*sa;
            if(va<81*81*100)continue;
            used++;
            search:for(int dy:SHIFTS)for(int dx:SHIFTS){
                int offset=dy*96+dx,sb=0,bb=0,ab=0;
                for(int j=0;j<18;j+=2)for(int i=0;i<18;i+=2){
                    int k=origin+j*96+i,u=a[k],v=b[k+offset];
                    sb+=v;bb+=v*v;ab+=u*v;
                }
                int vb=81*bb-sb*sb,cov=81*ab-sa*sb;
                if(vb>=81*81*100&&cov>0&&(double)cov*cov>.41*.41*va*vb){
                    if(++same>=6)return false;
                    break search;
                }
            }
        }
        return used>=6&&same*3<used;
    }

    private static boolean changed(int[] a,int[] b) {
        int sum=0;
        for(int i=0;i<1024;i++)sum+=a[i]-b[i];
        int bias=sum/1024,diff=0;
        for(int i=0;i<1024;i++)diff+=Math.abs(a[i]-b[i]-bias);
        return diff>1024*11;
    }
}
