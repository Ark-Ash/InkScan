package ink.scan;

import java.util.Arrays;
import java.util.Random;

public final class FlattenTest {
    private static final int W=720, H=960;
    private static final int[] RULES={80,120,160,200,240,280,320,360,400,440,480,
            520,560,600,640,680,720,760,800,840,880};
    private static final int BLUE=0xff2752bc, RED=0xffbd293e;

    private static void check(boolean b,String what) {
        if(!b) throw new AssertionError(what);
    }

    // Printed lines, interrupted by occasional pen marks, on unevenly lit paper.
    private static int[] paper(int[] lines, int shape, boolean notes) {
        int[] p=new int[W*H];
        Random rng=new Random(124);
        for(int x=0;x<W;x++) {
            double u=2.0*x/(W-1)-1;
            int shade=232+(int)(u*15);
            for(int y=0;y<H;y++) p[y*W+x]=0xff000000|(shade+rng.nextInt(7)-3)*0x10101;
            if(x<32 || x>W-33) continue;
            for(int row=0;row<lines.length;row++) {
                double sag=0;
                switch(shape) {
                    case 1: sag=24*(1-u*u); break;
                    case 2: sag=(row-10)*2.1*(1-u*u)*(1+.35*u)+u*5; break;
                    case 3: sag=17*u; break;
                    case 4: sag=(row%2==0?12:-12)*(1-u*u); break;
                    case 5: sag=-18*Math.cos(u*2.6)+4*u; break;
                }
                int y=lines[row]+(int)Math.round(sag);
                p[y*W+x]=0xff000000|(shade-38)*0x10101;
                if(notes && x>95 && x<580 && (x+row*41)%110<77) {
                    int ink=(row%3==0?BLUE:row%3==1?RED:0xff252525);
                    for(int dy=-18;dy<=1;dy++) {
                        if((x+row*5)%16<3 || (x+dy)%23<2) p[(y+dy)*W+x]=ink;
                    }
                }
            }
        }
        return p;
    }

    // In the blank left and right margins, pick each rule by its vertical order.
    // Compare its weighted center with all other measured centers on that row.
    private static double rms(int[] p,boolean notes) {
        double[] sum=new double[RULES.length], sq=new double[RULES.length];
        int n=0;
        for(int x=35;x<W-35;x+=3) {
            if(notes && x>90 && x<590) continue;
            int row=0;
            int paper=p[x]&255;
            for(int y=2;y<H-2;y++) {
                int d=paper-(p[y*W+x]&255);
                if(d<8) continue;
                int next=Math.max(0,paper-(p[(y+1)*W+x]&255));
                double pos=y+next/(double)(d+next);
                check(row<RULES.length,"extra ruling");
                sum[row]+=pos;
                sq[row]+=pos*pos;
                row++;
                y+=3;
            }
            check(row==RULES.length,"lost ruling at "+x);
            n++;
        }
        double variance=0;
        for(int i=0;i<sum.length;i++) variance+=sq[i]/n-Math.pow(sum[i]/n,2);
        return Math.sqrt(variance/sum.length);
    }

    private static void correct(int shape,boolean notes) {
        int[] p=paper(RULES,shape,notes);
        int[] before=p.clone();
        double old=rms(p,notes);
        check(Flatten.apply(p,W,H),"missed curved rules "+shape);
        double now=rms(p,notes);
        System.out.printf("Shape %d (%s) RMS deviation %.2f -> %.2f px%n",shape,notes?"margins":"whole ruling",old,now);
        check(now<1.1 && now<old*.35,"curvature remains");
        int red=0, blue=0;
        for(int i=0;i<p.length;i++) {
            check(p[i]>>>24==255,"alpha lost");
            if(p[i]==RED) red++;
            if(p[i]==BLUE) blue++;
            if(i<W || i>=p.length-W) check(p[i]==before[i],"border cropped");
        }
        if(notes) check(red>3000 && blue>3000,"ink colors lost");
        unchanged("already corrected",p);
    }

    private static void unchanged(String name,int[] p) {
        int[] original=p.clone();
        check(!Flatten.apply(p,W,H),name+" incorrectly detected");
        check(Arrays.equals(p,original),name+" modified");
    }

    public static void main(String[] args) {
        correct(1,true); correct(1,false);
        correct(2,true); correct(2,false);
        correct(5,true); correct(5,false);
        unchanged("flat",paper(RULES,0,true));
        unchanged("tilted but straight",paper(RULES,3,true));
        unchanged("incompatible bends",paper(RULES,4,false));
        unchanged("diagram",paper(new int[]{80,182,203,265,370,440,472,540,680,760,800,880},1,false));
        unchanged("few lines",paper(new int[]{200,360,520,680},1,false));
        unchanged("unruled",paper(new int[0],0,false));
        check(!Flatten.apply(new int[256],16,16),"too small");
        check(!Flatten.apply(new int[0],W,H),"truncated");
        System.out.println("FlattenTest OK");
    }
}
