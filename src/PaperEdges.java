package ink.scan;

/** Near-frontal paper: segment inward brightness transitions, then fit one line per side.
 * The oblique-line detector in Vision remains the fallback for strongly tilted pages.
 */
final class PaperEdges {
    private static final int LIMIT=416, ROWS=64;
    private static final class Side {
        float m,b,score;
        float at(float x){return m*x+b;}
    }

    // Depth-four tree trained with test/train_edges.py. Equal leaves folded.
    private static int probability(int a,int b,int c,int d,int e){
        int diff=c-b,wide=d-a,k=Math.min(diff,wide);
        if(k<=9){
            if(k<=4)return diff<=3?0:3;
            if(k<=6)return Math.abs(b-a)<=8?31:0;
            return Math.abs(b-a)<=7?(diff<=8?51:82):(Math.abs(diff-wide)<=24?4:0);
        }
        if(Math.abs(d-e)>9)return Math.abs(d-e)<=13?28:0;
        return Math.abs(b-a)<=11?(Math.abs(c-d)<=8?97:61):2;
    }

    private static int avg(int[] g,int p,int step){
        return (g[p-step]+2*g[p]+g[p+step])>>2;
    }
    private static Side side(int[] g,int n,int size,int along,int normal,int origin){
        int stop=size*2/5;
        // Only vote for non-zero gradients. Pack the position and weight together.
        char[] peaks=new char[ROWS*stop];
        int pad=n/8+2,count=0;
        int[] vote=new int[stop+2*pad],end=new int[ROWS];
        int[] pos=new int[ROWS];
        for(int row=0;row<ROWS;row++){
            int y=Math.round(n*(.09f+.82f*row/(ROWS-1)));
            pos[row]=y;
            for(int x=3;x<stop;x++){
                int p=origin+y*along+x*normal;
                int b=avg(g,p-2*normal,along),c=avg(g,p+2*normal,along);
                if(c-b<4)continue;
                int a=avg(g,p-Math.min(6,x)*normal,along),d=avg(g,p+6*normal,along);
                int e=avg(g,p+10*normal,along);
                int model=probability(a,b,c,d,e);
                // A binding or a stack of pages can interrupt the outside band.
                int contrast=Math.min(25,c-b);
                peaks[count++]=(char)((x<<8)|(model+contrast+(c-b>=12&&d>=b+8?20:0)));
            }
            end[row]=count;
        }
        Side best=new Side();
        int mid=n/2;
        for(int j=-n/8;j<=n/8;j++){
            float m=2f*j/n;
            java.util.Arrays.fill(vote,0);
            int k=0;
            for(int r=0;r<ROWS;r++){
                int shift=pad-Math.round(m*(pos[r]-mid));
                while(k<end[r]){
                    int peak=peaks[k++];
                    vote[(peak>>8)+shift]+=peak&255;
                }
            }
            for(int x=pad+4;x<pad+stop-1;x++){
                int s=vote[x-1]+2*vote[x]+vote[x+1];
                float score=s/(4f*ROWS)/(1+Math.abs(m)*.8f);
                if(score<=best.score)continue;
                best.score=score;
                best.m=m;
                best.b=x-pad+.5f-m*mid+(vote[x+1]-vote[x-1])/(float)(s-vote[x]);
            }
        }
        if(normal<0){best.m=-best.m;best.b=size-best.b;}
        return best;
    }
    static float[] detect(byte[] pixels,int w,int h){
        float scale=Math.min(1f,LIMIT/(float)Math.max(w,h));
        int W=Math.round(w*scale),H=Math.round(h*scale);
        if(Math.min(W,H)<124)return null;
        int[] g=new int[W*H];
        int d=(int)(.28f/scale);
        for(int r=0;r<H;r++)for(int c=0;c<W;c++){
            int p=(int)((r+.5)*h/H)*w+(int)((c+.5)*w/W);
            g[r*W+c]=((pixels[p-d*w-d]&255)+(pixels[p-d*w+d]&255)
                    +(pixels[p+d*w-d]&255)+(pixels[p+d*w+d]&255))>>2;
        }
        Side left=side(g,H,W,W,1,0),right=side(g,H,W,W,-1,W-1);
        Side top=side(g,W,H,1,W,0),bottom=side(g,W,H,1,-W,(H-1)*W);
        Side[] sides={top,right,bottom,left};
        int strong=0;
        float best=0;
        for(Side s:sides){
            if(s.score<11)return null;
            if(s.score>=26)strong++;
            best=Math.max(best,s.score);
        }
        // Wide perspective changes and ambiguous layers need the full-angle search.
        if(strong<3||best<48||Math.abs(left.m-right.m)>.125f||Math.abs(top.m-bottom.m)>.125f)return null;
        float[] q=new float[8];
        for(int i=0;i<4;i++){
            Side row=i<2?top:bottom,col=i==0||i==3?left:right;
            float x=(col.b+col.m*row.b)/(1-col.m*row.m);
            float y=row.at(x);
            if(x<0||y<0||x>W||y>H)return null;
            q[i*2]=x/W;q[i*2+1]=y/H;
        }
        return q;
    }
}
